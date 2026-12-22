package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.cheapestCut
import io.github.charlietap.chasm.compiler.backend.analysis.loopCrossings
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes

@InternalChasmApi
class PlannedChunk(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    val ordinal: Int,
    val method: MethodRef,
    val frame: ChunkFrame,
)

@InternalChasmApi
class ChunkGroup(
    val id: Int,
    val owner: String,
    val detached: Boolean,
    val chunks: List<PlannedChunk>,
)

@InternalChasmApi
class ContinuationIds internal constructor(
    private val targets: IntArray,
    private val cuts: IntArray,
    val count: Int,
) {

    fun id(position: Int): Int {

        val target = targets[position]
        if (target >= 0) {
            return target
        }

        return cuts[position]
    }

    internal fun withCuts(positions: List<Int>): ContinuationIds {

        if (positions.all { position -> id(position) >= 0 }) {
            return this
        }

        val extended = cuts.copyOf()
        var next = count
        for (position in positions) {
            if (targets[position] < 0 && extended[position] < 0) {
                extended[position] = next
                next++
            }
        }

        return ContinuationIds(targets, extended, next)
    }
}

@InternalChasmApi
class ChunkPlan internal constructor(
    val chunks: List<PlannedChunk>,
    val pending: List<ChunkGroup>,
    val continuations: ContinuationIds,
    val round: Int,
    internal val groups: List<ChunkGroup>,
    internal val entries: ChunkEntries,
)

@InternalChasmApi
interface ChunkNames {

    fun owner(function: CirFunction): String

    fun group(
        function: CirFunction,
        group: Int,
    ): String

    fun chunk(
        owner: String,
        function: CirFunction,
        ordinal: Int,
    ): MethodRef
}

@InternalChasmApi
class ChunkPlanner(
    private val limits: MethodLimits,
    private val names: ChunkNames,
    private val frames: ChunkFramePlanner,
    private val forcedInstructions: Int?,
) {

    init {
        require(forcedInstructions == null || forcedInstructions > 0) { "a forced split needs at least one instruction per chunk, not $forcedInstructions" }
    }

    fun plan(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): ChunkPlan {

        val function = plan.function
        val size = function.instructions.size
        val entries = ChunkEntries(plan)
        val crossings = loopCrossings(plan.table.jumps)
        val live = plan.liveness()?.let { solved -> solved::liveCount }

        val bounds = ArrayList<Int>()
        var start = 0
        while (start < size) {
            val limit = limit(sizes, start, size)
            val end = if (limit == size) size else cheapestCut(crossings, start, limit, live)
            bounds += start
            start = end
        }
        bounds += size

        val continuations = entries.targetIds().withCuts(bounds.subList(0, bounds.size - 1))

        val groups = ArrayList<ChunkGroup>()
        val chunks = ArrayList<PlannedChunk>()
        var groupStart = 0
        while (groupStart < bounds.size - 1) {

            var groupEnd = groupStart + 1
            if (size > limits.chunkGroupInstructions) {
                while (groupEnd < bounds.size - 1 && bounds[groupEnd + 1] - bounds[groupStart] <= limits.chunkGroupInstructions) {
                    groupEnd++
                }
            } else {
                groupEnd = bounds.size - 1
            }

            val id = groups.size
            val detached = size > limits.chunkGroupInstructions
            val owner = if (detached) names.group(function, id) else names.owner(function)
            val members = ArrayList<PlannedChunk>()
            for (index in groupStart until groupEnd) {
                val chunk = planned(plan, entries, bounds[index], bounds[index + 1], index, names.chunk(owner, function, index))
                members += chunk
                chunks += chunk
            }
            groups += ChunkGroup(id, owner, detached, members)
            groupStart = groupEnd
        }

        return ChunkPlan(chunks, groups, continuations, round = 0, groups, entries)
    }

    fun recut(
        plan: FunctionPlan,
        previous: ChunkPlan,
        requests: List<CutRequest>,
    ): ChunkPlan {

        val function = plan.function
        val ordered = requests.sortedBy { request -> request.chunk.start }
        val cuts = ArrayList<Int>(ordered.size)
        var nextOrdinal = previous.chunks.size
        val replacements = HashMap<Int, List<PlannedChunk>>()

        for (request in ordered) {
            val chunk = request.chunk
            val cut = cutPosition(chunk, request.measured)
            cuts += cut
            val first = planned(plan, previous.entries, chunk.start, cut, chunk.ordinal, chunk.method)
            val second = planned(plan, previous.entries, cut, chunk.end, nextOrdinal, names.chunk(chunk.method.owner, function, nextOrdinal))
            nextOrdinal++
            replacements[chunk.ordinal] = listOf(first, second)
        }

        val continuations = previous.continuations.withCuts(cuts)

        val groups = ArrayList<ChunkGroup>()
        val pending = ArrayList<ChunkGroup>()
        for (group in previous.groups) {

            val members = group.chunks.flatMap { chunk -> replacements[chunk.ordinal] ?: listOf(chunk) }
            val rebuilt = ChunkGroup(group.id, group.owner, group.detached, members)
            groups += rebuilt

            val cutParts = group.chunks.flatMap { chunk -> replacements[chunk.ordinal].orEmpty() }
            if (cutParts.isEmpty()) {
                continue
            }
            pending += if (group.detached) rebuilt else ChunkGroup(group.id, group.owner, detached = false, cutParts)
        }

        val chunks = groups.flatMap { group -> group.chunks }.sortedBy { chunk -> chunk.ordinal }

        return ChunkPlan(chunks, pending, continuations, previous.round + 1, groups, previous.entries)
    }

    private fun planned(
        plan: FunctionPlan,
        entries: ChunkEntries,
        start: Int,
        end: Int,
        ordinal: Int,
        method: MethodRef,
    ): PlannedChunk {

        val chunkEntries = entries.of(start, end)

        return PlannedChunk(start, end, chunkEntries, ordinal, method, frames.frame(plan, start, end, chunkEntries))
    }

    private fun limit(
        sizes: MethodSizes,
        start: Int,
        size: Int,
    ): Int {

        val forced = forcedInstructions
        if (forced != null) {
            return minOf(size, start + forced)
        }

        return minOf(sizes.reach(start, limits.chunk - limits.chunkOverhead, size), start + limits.chunkInstructions, size)
    }

    private fun cutPosition(
        chunk: PlannedChunk,
        measured: Int,
    ): Int {

        val length = chunk.end - chunk.start
        val proposed = if (measured > 0) {
            chunk.start + (length.toLong() * limits.chunk * RECUT_NUMERATOR / (measured.toLong() * RECUT_DENOMINATOR)).toInt()
        } else {
            chunk.start + length / 2
        }

        return proposed.coerceIn(chunk.start + 1, chunk.end - 1)
    }

    private companion object {
        const val RECUT_NUMERATOR = 9
        const val RECUT_DENOMINATOR = 10
    }
}

internal class ChunkEntries(
    plan: FunctionPlan,
) {

    private val function = plan.function

    private val size = function.instructions.size

    private val handlerTargets = BooleanArray(size + 1).also { targets ->
        function.exceptions?.regions?.forEach { region -> region.catches.forEach { handler -> targets[handler.target.index] = true } }
    }

    private val firstSource = IntArray(size + 1) { Int.MAX_VALUE }

    private val lastSource = IntArray(size + 1) { -1 }

    private val jumpTargets = BooleanArray(size + 1)

    init {
        val jumps = plan.table.jumps
        function.instructions.forEachIndexed { position, instruction ->
            val enteredAnywhere = instruction is AdminInstruction.JumpTableS && instruction.targets.size - 1 > LARGE_JUMP_TABLE
            for (edge in jumps.start[position] until jumps.end(position)) {
                val target = jumps.targets[edge]
                jumpTargets[target] = true
                firstSource[target] = if (enteredAnywhere) -1 else minOf(firstSource[target], position)
                lastSource[target] = maxOf(lastSource[target], position)
            }
        }
    }

    fun targetIds(): ContinuationIds {

        var next = 0
        val targets = IntArray(size + 1) { position ->
            if (position < size && (position == 0 || handlerTargets[position] || jumpTargets[position])) next++ else -1
        }

        return ContinuationIds(targets, IntArray(size + 1) { -1 }, next)
    }

    fun of(
        start: Int,
        end: Int,
    ): IntArray {

        var count = 0
        for (position in start until end) {
            if (entry(position, start, end)) {
                count++
            }
        }

        val entries = IntArray(count)
        var next = 0
        for (position in start until end) {
            if (entry(position, start, end)) {
                entries[next++] = position
            }
        }

        return entries
    }

    private fun entry(
        position: Int,
        start: Int,
        end: Int,
    ): Boolean {
        return position == start || handlerTargets[position] || firstSource[position] < start || lastSource[position] >= end
    }
}
