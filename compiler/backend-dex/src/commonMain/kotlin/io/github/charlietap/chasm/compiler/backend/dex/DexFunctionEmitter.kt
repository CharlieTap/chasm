package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.gc.UnsupportedShape
import io.github.charlietap.chasm.compiler.backend.dex.abi.chunkName
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionAnalysis
import io.github.charlietap.chasm.compiler.backend.dex.binding.BatchConstants
import io.github.charlietap.chasm.compiler.backend.dex.lower.CHUNK_WINDOW_WORDS
import io.github.charlietap.chasm.compiler.backend.dex.lower.ENTRY_BITS
import io.github.charlietap.chasm.compiler.backend.dex.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.dex.lower.HomeMismatch
import io.github.charlietap.chasm.compiler.backend.dex.lower.LowerContext
import io.github.charlietap.chasm.compiler.backend.dex.lower.LoweringRejection
import io.github.charlietap.chasm.compiler.backend.dex.lower.OBJECT_FRAME_TYPE
import io.github.charlietap.chasm.compiler.backend.dex.lower.RegisterHomes
import io.github.charlietap.chasm.compiler.backend.dex.lower.Registers
import io.github.charlietap.chasm.compiler.backend.dex.lower.SlotKindConflict
import io.github.charlietap.chasm.compiler.backend.dex.lower.UnitCounter
import io.github.charlietap.chasm.compiler.backend.dex.lower.frameCost
import io.github.charlietap.chasm.compiler.backend.dex.lower.lowerDispatcher
import io.github.charlietap.chasm.compiler.backend.dex.lower.lowerFunctionBody
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkNames
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.CompletedChunk
import io.github.charlietap.chasm.compiler.backend.shape.CutRequest
import io.github.charlietap.chasm.compiler.backend.shape.DispatcherResult
import io.github.charlietap.chasm.compiler.backend.shape.EmittedMethod
import io.github.charlietap.chasm.compiler.backend.shape.FunctionEmitter
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.Refusal
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.WholeAttempt
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.CodeEmitter
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.DexterMethodTooLargeException
import io.github.charlietap.dexter.MemberAccess

internal class DexFunctionEmitter(
    private val worker: DexWorkerState,
    private val limits: MethodLimits,
    private val output: BatchOutput,
    private val homes: HomeAssigner,
    private val chunkEmitters: ChunkEmitterFactory,
) : FunctionEmitter<DexFragment> {

    private val groups = DexGroupEmitter(worker, limits, homes, chunkEmitters)

    override fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt {

        val function = plan.function
        val analysis = worker.functionAnalysis(plan, memory)
        if (functionRegisters(analysis, null).count > limits.frame) {
            return WholeAttempt.Refused(Refusal.Homes)
        }

        val assigned = try {
            homes.assign(plan, FrameEntry.Fresh)
        } catch (rejection: LoweringRejection) {
            return WholeAttempt.Rejected(rejectionReason(function, rejection))
        }
        val registers = functionRegisters(analysis, assigned)
        if (registers.count >= limits.homes) {
            return WholeAttempt.Refused(Refusal.Homes)
        }

        val method = worker.functionMethod(function.index)
        val counter = UnitCounter(function.instructions.size, inlineAccesses(analysis))
        worker.constants.beginMethod()
        val body = output.code.beginStaticMethod(worker.references.of(method), registers.count, MemberAccess.Public, limits.guard)
        val facts = worker.newEmissionFacts()
        val siteRecorder = if (worker.options.stacktraces) SiteRecorder() else null

        return try {
            worker.recordingFacts(facts) {
                LowerContext(worker, function, analysis, registers, assigned, Emitter(body, worker.references, siteRecorder), counter = counter).lowerFunctionBody()
            }
            body.assemble()
            val sites = siteRecorder?.sites() ?: MethodSites.EMPTY
            WholeAttempt.Emitted(DexEmittedMethod(body, worker, facts, method, counter.sizes(body.codeUnits), sites))
        } catch (_: DexterMethodTooLargeException) {
            WholeAttempt.Aborted(counter.sizes(), counter.measuredPositions)
        } catch (rejection: LoweringRejection) {
            body.abort()
            WholeAttempt.Rejected(rejectionReason(function, rejection))
        } catch (unsupported: UnsupportedShape) {
            body.abort()
            WholeAttempt.Rejected(unsupported.message ?: UNSUPPORTED)
        }
    }

    override fun chunks(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<DexFragment> {
        return if (group.detached) groups.detached(plan, chunks, group) else groups.attached(plan, chunks, group, output.code)
    }

    override fun dispatcher(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<DexFragment>>,
    ): DispatcherResult {

        staged.forEach { code -> code.fragments.forEach(output.file::add) }

        val function = plan.function
        val analysis = worker.functionAnalysis(plan, plan.memory)
        val registers = dispatcherRegisters(analysis)
        val slotFrameCost = (plan.frame.frameSlots * SLOT_BYTES + UNIT_BYTES - 1) / UNIT_BYTES
        val cost = frameCost(registers) + completed.maxOf { chunk -> chunk.frameCost } + slotFrameCost
        val method = worker.functionMethod(function.index)
        worker.constants.beginMethod()
        val body = output.code.beginStaticMethod(worker.references.of(method), registers.count, MemberAccess.Public, limits.dispatcher)
        try {
            LowerContext(worker, function, analysis, registers, null, Emitter(body, worker.references))
                .lowerDispatcher(completed.map { chunk -> chunk.method }, dispatchTable(chunks), cost)
            body.finish()
            worker.constants.finishMethod()
        } catch (_: DexterMethodTooLargeException) {
            return DispatcherResult.Rejected("function needs ${completed.size} chunks, more than one dispatcher holds")
        } catch (failure: Throwable) {
            body.abort()
            throw failure
        }

        return DispatcherResult.Emitted(method)
    }

    private fun inlineAccesses(analysis: FunctionAnalysis): BooleanArray? {

        val plan = analysis.facts.plan
        val accesses = plan.table.accesses
        val inlineMemory = worker.inlineMemory
        if (!analysis.usesInlineMemory || inlineMemory == null) {
            return null
        }

        val inlineAccesses = BooleanArray(plan.function.instructions.size)
        var anyInline = false
        for (index in 0 until accesses.count) {
            if (accesses.memories[index] == inlineMemory.index) {
                inlineAccesses[accesses.positions[index]] = true
                anyInline = true
            }
        }

        return if (anyInline) inlineAccesses else null
    }

    private companion object {
        const val SLOT_BYTES = 8
        const val UNIT_BYTES = 32
    }
}

internal class DexGroupEmitter(
    private val worker: DexWorkerState,
    private val limits: MethodLimits,
    private val homes: HomeAssigner,
    private val chunkEmitters: ChunkEmitterFactory,
) {

    fun attached(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
        code: ClassBuilder,
    ): ChunkResult<DexFragment> {
        return emitGroup(plan, chunks, group, chunkEmitters.emitter(code, group.owner, worker.constants))
    }

    fun detached(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<DexFragment> {

        val scratch = worker.scratchDexter.beginFile()
        try {
            val builder = worker.codeClassBuilder(scratch, group.owner)
            val constants = BatchConstants().also { batch -> batch.begin(group.owner) }
            val result = emitGroup(plan, chunks, group, chunkEmitters.emitter(builder, group.owner, constants))

            if (result !is ChunkResult.Emitted || result.cuts.isNotEmpty()) {
                scratch.abort()
                return if (result is ChunkResult.Emitted) ChunkResult.Emitted<DexFragment>(group, emptyList(), result.cuts, code = null, facts = null) else result
            }

            constants.declare(builder)
            val fragment = scratch.detach()

            return ChunkResult.Emitted(group, result.completed, emptyList(), StagedCode(generated = listOf(group.owner), fragments = listOf(fragment)), result.facts)
        } catch (failure: Throwable) {
            scratch.abort()
            throw failure
        }
    }

    private fun emitGroup(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
        chunkEmitter: ChunkEmitter,
    ): ChunkResult<DexFragment> {

        val function = plan.function
        val analysis = worker.functionAnalysis(plan, plan.memory)
        if (chunkRegisters(analysis, null, null).count > limits.frame) {
            return ChunkResult.Rejected(FRAME_TOO_LARGE)
        }

        val completed = ArrayList<CompletedChunk>()
        val cuts = ArrayList<CutRequest>()
        val groupFacts = worker.newEmissionFacts()
        for (planned in group.chunks) {
            if (chunks.round == 0 && planned.ordinal in worker.options.overflowingChunks) {
                cuts += CutRequest(planned, UNMEASURED)
                continue
            }
            val chunkFacts = worker.newEmissionFacts()
            val chunk = try {
                worker.recordingFacts(chunkFacts) {
                    chunkEmitter.emit(analysis, homes.assign(plan, FrameEntry.Restored), planned, chunks.continuations)
                }
            } catch (rejection: LoweringRejection) {
                return ChunkResult.Rejected(rejectionReason(function, rejection))
            } catch (unsupported: UnsupportedShape) {
                return ChunkResult.Rejected(unsupported.message ?: UNSUPPORTED)
            }
            if (chunk == null) {
                cuts += CutRequest(planned, UNMEASURED)
            } else {
                completed += CompletedChunk(planned.ordinal, chunk.method, chunk.cost, chunk.sites)
                groupFacts.merge(chunkFacts)
            }
        }

        return ChunkResult.Emitted(group, completed, cuts, code = null, facts = groupFacts)
    }

    private companion object {
        const val FRAME_TOO_LARGE = "frame too large"
        const val UNMEASURED = 0
    }
}

private fun rejectionReason(
    function: CirFunction,
    rejection: LoweringRejection,
): String {
    return when (rejection) {
        is SlotKindConflict -> "f${function.index.index}: slot ${rejection.slot} at ${rejection.position} has no settled kind"
        is HomeMismatch -> "f${function.index.index}: managed references need register homes: ${rejection.message}"
        else -> rejection.message ?: UNSUPPORTED
    }
}

private const val UNSUPPORTED = "unsupported"

internal class DexEmittedMethod(
    private val body: CodeEmitter,
    private val worker: DexWorkerState,
    private val facts: EmissionFacts,
    private val method: MethodRef,
    override val sizes: MethodSizes,
    override val sites: MethodSites,
) : EmittedMethod {

    override fun keep(): MethodRef {

        body.finish()
        worker.constants.finishMethod()
        worker.emissionFacts.merge(facts)

        return method
    }

    override fun discard() {
        body.abort()
    }
}

internal interface HomeAssigner {

    fun assign(
        plan: FunctionPlan,
        entry: FrameEntry,
    ): RegisterHomes
}

internal class RegisterHomesAssigner : HomeAssigner {

    override fun assign(
        plan: FunctionPlan,
        entry: FrameEntry,
    ): RegisterHomes {
        return RegisterHomes(plan.kinds(entry), plan.initialised(entry))
    }
}

internal class DexChunkNames(
    private val worker: DexWorkerState,
) : ChunkNames {

    override fun owner(function: CirFunction): String {
        return worker.codeClass(function.index)
    }

    override fun group(
        function: CirFunction,
        group: Int,
    ): String {
        return worker.context.names.chunks(function.index.index, group)
    }

    override fun chunk(
        owner: String,
        function: CirFunction,
        ordinal: Int,
    ): MethodRef {
        val name = worker.functionMethod(function.index).name
        return MethodRef(owner, chunkName(name, ordinal), listOf(worker.context.bindingType, CONTEXT_TYPE, "I", "I", "I", OBJECT_FRAME_TYPE), "I")
    }
}

private fun dispatchTable(chunks: ChunkPlan): LongArray {

    val continuations = chunks.continuations
    val table = LongArray(continuations.count) { -1L }
    for (chunk in chunks.chunks) {
        chunk.entries.forEachIndexed { local, entry ->
            val id = continuations.id(entry)
            if (id >= 0) {
                table[id] = (chunk.ordinal.toLong() shl ENTRY_BITS) or local.toLong()
            }
        }
    }

    return table
}

private fun functionRegisters(
    analysis: FunctionAnalysis,
    homes: RegisterHomes?,
): Registers {

    val facts = analysis.facts
    val window = facts.window

    return Registers(
        frameSlots = facts.plan.frame.frameSlots,
        temporaries = window.temporaries,
        windowWords = window.windowWords,
        parameterWords = facts.signature.argumentWords,
        cachedConstants = analysis.cachedConstants.size,
        unsafeMemory = analysis.unsafeMemory,
        inlineMemory = analysis.usesInlineMemory,
        callBuffer = facts.lanes.valueWords > 0,
        homes = homes,
    )
}

private fun dispatcherRegisters(analysis: FunctionAnalysis): Registers {
    return Registers(
        frameSlots = 0,
        temporaries = 0,
        windowWords = CHUNK_WINDOW_WORDS + 1,
        parameterWords = analysis.facts.signature.argumentWords,
        cachedConstants = 0,
        unsafeMemory = false,
        inlineMemory = false,
        savesStack = true,
        callBuffer = false,
        chunk = true,
    )
}
