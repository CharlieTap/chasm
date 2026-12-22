package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.BlockWorklist
import io.github.charlietap.chasm.compiler.backend.analysis.orInto
import io.github.charlietap.chasm.compiler.backend.analysis.setBit
import io.github.charlietap.chasm.compiler.backend.function.ExitSlots
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.HandlerEdge
import io.github.charlietap.chasm.compiler.backend.function.UniformExits

@InternalChasmApi
class ChunkPaths internal constructor(
    val loads: List<SlotSet>,
    val saves: Map<Int, SlotSet>,
    val tableSaves: SlotSet,
) {

    val allLoads: SlotSet = loads.reduce { all, slots -> all union slots }

    val sharedLoads: SlotSet = loads.reduce { shared, slots -> shared intersect slots }

    fun entryStubs(sizes: EntryStubSizes): List<EntryStub> {

        val stubs = ArrayList<EntryStub>()
        loads.indices.groupBy { entry -> loads[entry] - sharedLoads }.forEach { (slots, entries) ->
            val repeated = (entries.size - 1) * slots.size * sizes.load
            val dispatched = (entries.last() - entries.first()) * sizes.switchCase + sizes.switch
            when {
                slots.isEmpty() -> Unit
                dispatched < repeated -> stubs += EntryStub(slots, entries)
                else -> entries.mapTo(stubs) { entry -> EntryStub(slots, listOf(entry)) }
            }
        }

        return stubs
    }
}

@InternalChasmApi
class EntryStub internal constructor(
    val slots: SlotSet,
    val entries: List<Int>,
) {

    val span: IntRange
        get() {
            return entries.first()..entries.last()
        }

    fun entryAt(entry: Int): Int {
        return if (entries.binarySearch(entry) >= 0) entry else entries.last()
    }
}

@InternalChasmApi
data class EntryStubSizes(
    val load: Int,
    val switchCase: Int,
    val switch: Int,
)

internal class ChunkPathPlanner(
    private val plan: FunctionPlan,
    private val limits: MethodLimits,
    private val start: Int,
    private val end: Int,
    private val entries: IntArray,
    private val held: SlotSet,
) {

    private val instructions = plan.function.instructions

    private val jumps = plan.table.jumps

    private val blocks = plan.table.blocks

    private val firstBlock = blocks.blockAt[start]

    private val blockCount = blocks.blockAt[end - 1] - firstBlock + 1

    private val words = held.bits.size

    private val raises = BooleanArray(blockCount) { index ->
        plan.regionAt(blockStart(index)) >= 0 && (blockStart(index) until blockEnd(index)).any(plan.edges::raises)
    }

    private val leavesByTable = BooleanArray(blockCount) { index ->
        val instruction = instructions[blockEnd(index) - 1]
        instruction is AdminInstruction.JumpTableS && limits.leavesByTable(instruction.targets, start until end)
    }

    private val changed = LongArray(blockCount * words)

    private val exitSaves = LinkedHashMap<Int, LongArray>()

    private val tableSaves = LongArray(words)

    private val pending = BlockWorklist(blockCount)

    init {
        solve()
    }

    fun separate(): ChunkPaths {

        val exits = SeparateExits(
            saves = exitSaves,
            tableSaves = tableSaves,
            nothing = LongArray(words),
            leavesByTable = { position -> leavesByTable[blocks.blockAt[position] - firstBlock] },
        )

        return ChunkPaths(loads(exits), exitSaves.mapValues { (_, slots) -> SlotSet(slots) }, SlotSet(tableSaves))
    }

    fun shared(): ChunkPaths {

        val saves = tableSaves.copyOf()
        exitSaves.values.forEach { slots -> slots.orInto(saves, words) }

        val loaded = LongArray(words)
        loads(UniformExits(saves)).forEach { slots -> slots.bits.orInto(loaded, words) }

        return ChunkPaths(List(entries.size) { SlotSet(loaded) }, exitSaves.mapValues { SlotSet(saves) }, SlotSet(saves))
    }

    private fun loads(exits: ExitSlots): List<SlotSet> {

        val live = plan.liveWithin(start, end, exits)

        return entries.map { entry ->
            val slots = LongArray(words)
            live.addLiveIn(entry, slots)
            SlotSet(slots) intersect held
        }
    }

    private fun solve() {

        for (index in 0 until blockCount) pending.add(index)

        while (true) {

            val index = pending.next()
            if (index < 0) {
                break
            }

            val slots = changed.copyOfRange(index * words, (index + 1) * words)
            addWrites(index, slots)
            leave(index, slots)
            raise(index, slots)
        }

        exitSaves.forEach { (target, slots) -> keep(slots, needed(target)) }
        keep(tableSaves, neededByTables())
    }

    private fun addWrites(
        index: Int,
        slots: LongArray,
    ) {

        val writes = plan.table.writes
        for (write in writes.start[blockStart(index)] until writes.start[blockEnd(index)]) {
            slots.setBit(writes.slots[write])
        }
    }

    private fun leave(
        index: Int,
        slots: LongArray,
    ) {

        val last = blockEnd(index) - 1
        for (edge in jumps.start[last] until jumps.end(last)) {
            reach(jumps.targets[edge], slots)
        }
        if (jumps.fallsThrough[last]) {
            reach(last + 1, slots)
        }

        if (leavesByTable[index]) {
            slots.orInto(tableSaves, words)
        }
    }

    private fun raise(
        index: Int,
        slots: LongArray,
    ) {

        if (!raises[index]) {
            return
        }

        plan.edges.forEachHandler(blockStart(index)) { handler -> reach(handler.target, slots.withDelivered(handler)) }
    }

    private fun LongArray.withDelivered(handler: HandlerEdge): LongArray {

        val slots = copyOf()
        handler.payloadSlots.forEach { slot -> slots.setBit(slot) }
        if (handler.carriesException) {
            slots.setBit(handler.referenceSlot)
        }

        return slots
    }

    private fun reach(
        target: Int,
        slots: LongArray,
    ) {

        if (target !in start until end) {
            slots.orInto(exitSaves.getOrPut(target) { LongArray(words) }, words)
            return
        }

        val index = blocks.blockAt[target] - firstBlock
        val offset = index * words
        var grown = false
        for (word in 0 until words) {
            val joined = changed[offset + word] or slots[word]
            grown = grown || joined != changed[offset + word]
            changed[offset + word] = joined
        }
        if (grown) {
            pending.add(index)
        }
    }

    private fun needed(target: Int): LongArray {

        val needed = LongArray(words)
        if (target >= instructions.size) {
            return needed
        }

        val liveness = plan.liveness() ?: return needed.apply { fill(-1L) }
        liveness.addLiveIn(target, needed)

        return needed
    }

    private fun neededByTables(): LongArray {

        val needed = LongArray(words)
        for (index in 0 until blockCount) {

            if (!leavesByTable[index]) {
                continue
            }

            val last = blockEnd(index) - 1
            val cases = jumps.targets.copyOfRange(jumps.start[last], jumps.end(last) - 1)
            cases.distinct()
                .filter { target -> cases.size > LARGE_JUMP_TABLE || target !in start until end }
                .forEach { target -> needed(target).orInto(needed, words) }
        }

        return needed
    }

    private fun keep(
        slots: LongArray,
        needed: LongArray,
    ) {
        for (word in 0 until words) slots[word] = slots[word] and needed[word] and held.bits[word]
    }

    private fun blockStart(index: Int): Int {
        return maxOf(blocks.leaders[firstBlock + index], start)
    }

    private fun blockEnd(index: Int): Int {
        return minOf(blocks.end(firstBlock + index), end)
    }
}

private class SeparateExits(
    private val saves: Map<Int, LongArray>,
    private val tableSaves: LongArray,
    private val nothing: LongArray,
    private val leavesByTable: (Int) -> Boolean,
) : ExitSlots {

    override fun liveAt(target: Int): LongArray {
        return saves[target] ?: nothing
    }

    override fun liveAtTable(position: Int): LongArray {
        return if (leavesByTable(position)) tableSaves else nothing
    }
}
