package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.BasicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.FrameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.SlotWriteTable
import io.github.charlietap.chasm.compiler.backend.analysis.basicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.clearBit
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.orInto
import io.github.charlietap.chasm.compiler.backend.analysis.setBit

@InternalChasmApi
class LivenessSolver(
    private val limit: Long,
) {

    fun solve(
        table: InstructionTable,
        frame: FrameFacts,
        edges: EdgeTransfers,
    ): SlotLiveness? {

        val function = table.forms.function
        if (!solves(function.instructions.size, frame.frameSlots)) {
            return null
        }

        return solve(livenessGraph(table, function, frame.frameSlots, edges))
    }

    internal fun solves(
        instructions: Int,
        slots: Int,
    ): Boolean {
        return instructions.toLong() * words(slots) <= limit
    }

    internal fun solve(graph: LivenessGraph): SlotLiveness {
        return SlotLiveness(graph, BlockLiveness(graph, 0, graph.blocks.blockAt.size, LongArray(graph.words)))
    }
}

@InternalChasmApi
class SlotLiveness internal constructor(
    private val graph: LivenessGraph,
    private val blocks: BlockLiveness,
) {

    val words: Int get() = graph.words

    fun liveCount(position: Int): Int {
        return blocks.liveCount(position)
    }

    fun addLiveIn(
        position: Int,
        into: LongArray,
    ) {
        blocks.addLiveIn(position, into)
    }

    fun liveWithin(
        start: Int,
        end: Int,
        exit: LongArray,
    ): SlotLiveness {
        return liveWithin(graph, start, end, exit)
    }
}

internal fun liveWithin(
    graph: LivenessGraph,
    start: Int,
    end: Int,
    exit: LongArray,
): SlotLiveness {
    return SlotLiveness(graph, BlockLiveness(graph, start, maxOf(start, end), exit))
}

internal class LivenessGraph(
    private val slots: Int,
    val blocks: BasicBlocks,
    val successorStart: IntArray,
    val successors: IntArray,
    val predecessorStart: IntArray,
    val predecessors: IntArray,
    val handlerStart: IntArray,
    val handlers: Array<HandlerEdge>,
    val handlerBlocks: IntArray,
    private val raising: BooleanArray,
    private val modes: ByteArray,
    private val writeOffsets: IntArray,
    private val writeSlots: IntArray,
    private val readOffsets: IntArray,
    private val readSlots: IntArray,
    private val unknownReads: BooleanArray?,
) {

    val words = words(slots)

    fun transfer(
        position: Int,
        bits: LongArray,
        handlerLiveIn: LongArray?,
    ) {

        if (modes[position] != SlotWriteTable.CONDITIONAL) {
            for (index in writeOffsets[position] until writeOffsets[position + 1]) {
                bits.clearBit(writeSlots[index])
            }
        }

        if (handlerLiveIn != null && raising[position]) {
            handlerLiveIn.orInto(bits, words)
        }

        for (index in readOffsets[position] until readOffsets[position + 1]) {
            bits.setBit(readSlots[index])
        }
        if (unknownReads?.get(position) == true) {
            readEverything(bits)
        }
    }

    fun transferCounting(
        position: Int,
        bits: LongArray,
        handlerLiveIn: LongArray?,
        count: Int,
    ): Int {

        var live = count
        if (modes[position] != SlotWriteTable.CONDITIONAL) {
            for (index in writeOffsets[position] until writeOffsets[position + 1]) {
                val slot = writeSlots[index]
                if (bits.hasBit(slot)) {
                    bits.clearBit(slot)
                    live--
                }
            }
        }

        if (handlerLiveIn != null && raising[position]) {
            for (word in 0 until words) {
                live += (handlerLiveIn[word] and bits[word].inv()).countOneBits()
                bits[word] = bits[word] or handlerLiveIn[word]
            }
        }

        for (index in readOffsets[position] until readOffsets[position + 1]) {
            val slot = readSlots[index]
            if (!bits.hasBit(slot)) {
                bits.setBit(slot)
                live++
            }
        }

        if (unknownReads?.get(position) != true) {
            return live
        }

        readEverything(bits)

        return slots
    }

    private fun readEverything(bits: LongArray) {
        for (word in 0 until slots / WORD_BITS) {
            bits[word] = -1L
        }
        if (slots % WORD_BITS != 0) {
            bits[slots / WORD_BITS] = bits[slots / WORD_BITS] or ((1L shl (slots % WORD_BITS)) - 1)
        }
    }
}

internal class BlockLiveness(
    private val graph: LivenessGraph,
    private val start: Int,
    private val end: Int,
    private val exit: LongArray,
) {
    private val blocks = graph.blocks
    private val words = graph.words
    private val first = if (start < end) blocks.blockAt[start] else 0
    private val last = if (start < end) blocks.blockAt[end - 1] else -1
    private val liveIn = LongArray(if (start < end) (last - first + 1) * words else 0)
    private val counts: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) { liveCounts() }

    init {
        if (start < end) {
            solve()
        }
    }

    fun liveCount(position: Int): Int {
        return if (position < start || position >= end) 0 else counts[position - start]
    }

    fun addLiveIn(
        position: Int,
        into: LongArray,
    ) {

        val block = blocks.blockAt[position]
        if (position == maxOf(blocks.leaders[block], start)) {
            liveIn.orInto(into, words, (block - first) * words)
            return
        }

        val bits = LongArray(words)
        val handlerLiveIn = LongArray(words)
        val delivered = LongArray(words)
        val handlers = handlerLiveIn(block, handlerLiveIn, delivered)
        liveOut(block, bits)
        for (index in blockEnd(block) - 1 downTo position) {
            graph.transfer(index, bits, handlers)
        }

        bits.orInto(into, words)
    }

    private fun solve() {

        val count = last - first + 1
        val scratch = LongArray(words)
        val handlerLiveIn = LongArray(words)
        val delivered = LongArray(words)
        val pending = IntArray(count)
        val queued = BooleanArray(count)
        var top = 0
        for (block in first..last) {
            pending[top++] = block
            queued[block - first] = true
        }

        while (top > 0) {

            val block = pending[--top]
            queued[block - first] = false
            val handlers = handlerLiveIn(block, handlerLiveIn, delivered)
            liveOut(block, scratch)
            for (position in blockEnd(block) - 1 downTo maxOf(blocks.leaders[block], start)) {
                graph.transfer(position, scratch, handlers)
            }

            val offset = (block - first) * words
            var changed = false
            for (word in 0 until words) {
                if (scratch[word] != liveIn[offset + word]) {
                    liveIn[offset + word] = scratch[word]
                    changed = true
                }
            }
            if (!changed) {
                continue
            }

            for (edge in graph.predecessorStart[block] until graph.predecessorStart[block + 1]) {
                val predecessor = graph.predecessors[edge]
                if (predecessor < first || predecessor > last || queued[predecessor - first]) {
                    continue
                }
                queued[predecessor - first] = true
                pending[top++] = predecessor
            }
        }
    }

    private fun handlerLiveIn(
        block: Int,
        into: LongArray,
        delivered: LongArray,
    ): LongArray? {

        val firstHandler = graph.handlerStart[block]
        val endHandler = graph.handlerStart[block + 1]
        if (firstHandler == endHandler) {
            return null
        }

        into.fill(0L)
        for (index in firstHandler until endHandler) {

            val target = graph.handlerBlocks[index]
            if (target == EXIT || target < first || target > last || blocks.leaders[target] < start) {
                exit.copyInto(delivered)
            } else {
                liveIn.copyInto(delivered, 0, (target - first) * words, (target - first + 1) * words)
            }

            val handler = graph.handlers[index]
            for (slot in handler.payloadSlots) {
                delivered.clearBit(slot)
            }
            if (handler.carriesException) {
                delivered.clearBit(handler.referenceSlot)
            }
            delivered.orInto(into, words)
        }

        return into
    }

    private fun blockEnd(block: Int): Int {
        return minOf(blocks.end(block), end)
    }

    private fun liveOut(
        block: Int,
        into: LongArray,
    ) {

        if (end < blocks.end(block)) {
            exit.copyInto(into)
            return
        }

        into.fill(0L)
        for (edge in graph.successorStart[block] until graph.successorStart[block + 1]) {
            val successor = graph.successors[edge]
            if (successor < first || successor > last || blocks.leaders[successor] < start) {
                exit.orInto(into, words)
            } else {
                liveIn.orInto(into, words, (successor - first) * words)
            }
        }
    }

    private fun liveCounts(): IntArray {

        val counts = IntArray(end - start)
        val bits = LongArray(words)
        val handlerLiveIn = LongArray(words)
        val delivered = LongArray(words)
        for (block in first..last) {

            val handlers = handlerLiveIn(block, handlerLiveIn, delivered)
            liveOut(block, bits)
            var count = 0
            for (word in bits) {
                count += word.countOneBits()
            }
            for (position in blockEnd(block) - 1 downTo maxOf(blocks.leaders[block], start)) {
                count = graph.transferCounting(position, bits, handlers, count)
                counts[position - start] = count
            }
        }

        return counts
    }
}

internal fun livenessGraph(
    table: InstructionTable,
    function: CirFunction,
    slots: Int,
    edges: EdgeTransfers,
): LivenessGraph {

    val instructions = function.instructions
    val size = instructions.size
    val jumps = table.jumps
    val isLeader = BooleanArray(size + 1)
    isLeader[0] = true
    for (edge in 0 until jumps.count) isLeader[jumps.targets[edge]] = true
    function.exceptions?.regions?.forEach { region ->
        isLeader[region.start.index] = true
        isLeader[region.end.index] = true
        region.catches.forEach { handler -> isLeader[handler.target.index] = true }
    }
    for (position in 0 until size) {
        val jumping = jumps.end(position) > jumps.start[position]
        if (position + 1 < size && (!jumps.fallsThrough[position] || jumping)) {
            isLeader[position + 1] = true
        }
    }

    var length = 0
    for (position in 0 until size) {
        if (length == MAX_BLOCK_INSTRUCTIONS) {
            isLeader[position] = true
        }
        if (isLeader[position]) {
            length = 0
        }
        length++
    }

    val blocks = basicBlocks(isLeader, size)
    val leaders = blocks.leaders
    val blockAt = blocks.blockAt
    val count = leaders.size
    val successorStart = IntArray(count + 1)
    var successors = IntArray(count * 2)
    var edgeCount = 0
    for (current in 0 until count) {

        val last = blocks.end(current) - 1
        val instruction = instructions[last]
        val targets = jumps.end(last) - jumps.start[last]
        if (edgeCount + targets + 2 > successors.size) {
            successors = successors.copyOf(maxOf(successors.size * 2, edgeCount + targets + 2))
        }

        if (jumps.fallsThrough[last]) {
            successors[edgeCount++] = if (last + 1 < size) blockAt[last + 1] else EXIT
        }
        for (edge in jumps.start[last] until jumps.end(last)) {
            val target = jumps.targets[edge]
            successors[edgeCount++] = if (target < size) blockAt[target] else EXIT
        }
        if (instruction is AdminInstruction.JumpTableS) {
            successors[edgeCount++] = EXIT
        }
        successorStart[current + 1] = edgeCount
    }

    val raising = if (edges.handlers.isEmpty()) NOTHING_RAISES else BooleanArray(size) { position -> edges.raises(position) }
    val handlerStart = IntArray(count + 1)
    val blockHandlers = ArrayList<HandlerEdge>()
    for (current in 0 until count) {
        if (raising !== NOTHING_RAISES && raisesWithin(raising, leaders[current], blocks.end(current))) {
            edges.forEachHandler(leaders[current]) { handler -> blockHandlers += handler }
        }
        handlerStart[current + 1] = blockHandlers.size
    }
    val handlerBlocks = IntArray(blockHandlers.size) { index ->
        val target = blockHandlers[index].target
        if (target < size) blockAt[target] else EXIT
    }

    val predecessorStart = IntArray(count + 1)
    for (edge in 0 until edgeCount) {
        if (successors[edge] != EXIT) {
            predecessorStart[successors[edge] + 1]++
        }
    }
    for (target in handlerBlocks) {
        if (target != EXIT) {
            predecessorStart[target + 1]++
        }
    }
    for (current in 0 until count) predecessorStart[current + 1] += predecessorStart[current]
    val predecessors = IntArray(predecessorStart[count])
    val next = predecessorStart.copyOf(count)
    for (current in 0 until count) {
        for (edge in successorStart[current] until successorStart[current + 1]) {
            val successor = successors[edge]
            if (successor != EXIT) {
                predecessors[next[successor]++] = current
            }
        }
        for (index in handlerStart[current] until handlerStart[current + 1]) {
            val target = handlerBlocks[index]
            if (target != EXIT) {
                predecessors[next[target]++] = current
            }
        }
    }

    return LivenessGraph(
        slots = slots,
        blocks = blocks,
        successorStart = successorStart,
        successors = successors,
        predecessorStart = predecessorStart,
        predecessors = predecessors,
        handlerStart = handlerStart,
        handlers = blockHandlers.toTypedArray(),
        handlerBlocks = handlerBlocks,
        raising = raising,
        modes = table.writes.modes,
        writeOffsets = table.writes.start,
        writeSlots = table.writes.slots,
        readOffsets = table.reads.start,
        readSlots = table.reads.slots,
        unknownReads = table.reads.unknown,
    )
}

private fun raisesWithin(
    raising: BooleanArray,
    start: Int,
    end: Int,
): Boolean {
    for (position in start until end) {
        if (raising[position]) {
            return true
        }
    }
    return false
}

private fun words(slots: Int): Int {
    return (slots + WORD_BITS - 1) / WORD_BITS
}

@InternalChasmApi
const val MAX_LIVENESS_WORDS = 16_000_000L

private val NOTHING_RAISES = BooleanArray(0)

private const val WORD_BITS = 64

private const val EXIT = -1

private const val MAX_BLOCK_INSTRUCTIONS = 128
