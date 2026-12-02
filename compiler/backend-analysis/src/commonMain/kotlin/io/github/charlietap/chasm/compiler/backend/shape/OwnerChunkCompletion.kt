package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts

@InternalChasmApi
class OwnerChunkCompletion<F>(
    private val chunkPlanner: ChunkPlanner,
    private val helpers: ChunkHelpers<F>,
    private val ledger: ShapeLedger,
) : ChunkCompletion<F> {

    override fun complete(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        emitter: FunctionEmitter<F>,
    ): FunctionOutcome {

        var current = chunks
        val kept = KeptChunks<F>()
        var preparedForSharing = false

        while (true) {

            val detached = current.pending.filter { group -> group.detached }
            if (!preparedForSharing && detached.isNotEmpty() && helpers.buildsOnOtherWorkers) {
                plan.prepareForSharing()
                preparedForSharing = true
            }

            val cuts = ArrayList<CutRequest>()
            for (groupResult in roundResults(plan, current, detached, emitter)) {
                when (val result = groupResult.result) {
                    is ChunkResult.Rejected -> return FunctionOutcome.Rejected(result.reason)
                    is ChunkResult.Emitted -> cuts += kept.keep(groupResult.group, result)
                }
            }

            if (cuts.isEmpty()) {
                break
            }

            cuts.sortBy { cut -> cut.chunk.start }
            val indivisible = cuts.firstOrNull { cut -> cut.chunk.end - cut.chunk.start == 1 }
            if (indivisible != null) {
                return FunctionOutcome.Rejected("instruction ${indivisible.chunk.start} too large for a method")
            }
            cuts.forEach { cut -> ledger.record(plan.function.index, ShapeEvent.ChunkCutAgain, cut.measured) }
            current = chunkPlanner.recut(plan, current, cuts)
        }

        return finish(plan, current, kept, emitter)
    }

    private fun finish(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        kept: KeptChunks<F>,
        emitter: FunctionEmitter<F>,
    ): FunctionOutcome {

        val ordered = chunks.chunks.map { chunk -> kept.completed(chunk.ordinal) }
        val code = kept.stagedCode()

        return when (val dispatcher = emitter.dispatcher(plan, chunks, ordered, code)) {
            is DispatcherResult.Rejected -> FunctionOutcome.Rejected(dispatcher.reason)
            is DispatcherResult.Emitted -> {
                val methods = ArrayList<MethodRef>(ordered.size + 1)
                methods += dispatcher.method
                ordered.forEach { chunk -> methods += chunk.method }
                FunctionOutcome.Emitted(
                    methods = methods,
                    chunkStarts = IntArray(chunks.chunks.size) { ordinal -> chunks.chunks[ordinal].start },
                    classes = code.flatMap { stagedCode -> stagedCode.generated },
                    groupFacts = kept.facts,
                )
            }
        }
    }

    private fun roundResults(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        detached: List<ChunkGroup>,
        emitter: FunctionEmitter<F>,
    ): List<GroupResult<F>> {

        val offered = helpers.offer(plan, chunks, detached)
        val results = ArrayList<GroupResult<F>>()
        try {
            for (group in chunks.pending) {
                if (!group.detached) {
                    results += GroupResult(group, emitter.chunks(plan, chunks, group))
                }
            }
            while (true) {
                val group = offered.claim() ?: break
                results += GroupResult(group, emitter.chunks(plan, chunks, group))
            }
            results += offered.results()
        } catch (failure: Throwable) {
            offered.close()
            throw failure
        }

        return results.sortedBy { result -> result.group.id }
    }
}

private class KeptChunks<F> {

    private val completed = HashMap<Int, CompletedChunk>()

    private val staged = HashMap<Int, StagedCode<F>>()

    val facts = ArrayList<EmissionFacts>()

    fun keep(
        group: ChunkGroup,
        result: ChunkResult.Emitted<F>,
    ): List<CutRequest> {

        result.completed.forEach { chunk -> completed[chunk.ordinal] = chunk }
        val code = result.code
        if (code != null) {
            staged[group.id] = code
        } else if (group.detached) {
            staged.remove(group.id)
        }
        val groupFacts = result.facts
        if (groupFacts != null) {
            facts += groupFacts
        }

        return result.cuts
    }

    fun completed(ordinal: Int): CompletedChunk {
        return completed.getValue(ordinal)
    }

    fun stagedCode(): List<StagedCode<F>> {
        return staged.keys.sorted().map { group -> staged.getValue(group) }
    }
}
