package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.setBit
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class ChunkFrame(
    val exits: IntArray,
    val leavesAnywhere: Boolean,
    val held: ByteArray,
    val reloads: BooleanArray,
    val spills: BooleanArray,
    val resources: IntArray,
    val usesMemory: Boolean,
    val protects: Boolean,
)

@InternalChasmApi
class ChunkFramePlanner(
    private val limits: MethodLimits,
    private val summarizer: FunctionSummarizer,
) {

    fun frame(
        plan: FunctionPlan,
        start: Int,
        end: Int,
        entries: IntArray,
    ): ChunkFrame {

        val function = plan.function
        val size = function.instructions.size
        val frameSlots = plan.frame.frameSlots
        val jumps = plan.table.jumps
        val kinds = plan.kinds(FrameEntry.Restored)

        val exits = LinkedHashSet<Int>()
        var leavesAnywhere = false
        val held = ByteArray(frameSlots)
        val written = BooleanArray(frameSlots)
        val state = ByteArray(frameSlots).also(kinds::initialKinds)
        val sequence = ByteArray(frameSlots)
        val reads = plan.table.reads
        val writes = plan.table.writes

        for (position in start until end) {

            var outside = 0
            for (edge in jumps.start[position] until jumps.end(position)) {
                val target = jumps.targets[edge]
                if (target < start || target >= end) {
                    exits += target
                    outside++
                }
            }
            val instruction = function.instructions[position]
            if (instruction is AdminInstruction.JumpTableS && (instruction.targets.size - 1 > LARGE_JUMP_TABLE || outside > limits.chunkTableExits)) {
                leavesAnywhere = true
            }

            if (position == start || kinds.leader(position)) {
                kinds.before(position, state)
            }
            if (kinds.reached(position) && instruction is AdminInstruction.CopySlotSequence) {
                state.copyInto(sequence)
                instruction.sourceSlots.forEachIndexed { index, source ->
                    val destination = instruction.destinationSlots[index]
                    if (source != destination) {
                        val kind = sequence[source]
                        held[source] = (held[source].toInt() or readHomes(plan, kinds, source, kind)).toByte()
                        written[destination] = true
                        held[destination] = (held[destination].toInt() or kinds.homes(destination, kind)).toByte()
                        sequence[destination] = kind
                    }
                }
            } else if (kinds.reached(position)) {
                if (reads.unknown?.get(position) == true) {
                    for (slot in 0 until frameSlots) held[slot] = (held[slot].toInt() or kinds.homeMask(slot)).toByte()
                }
                for (index in reads.start[position] until reads.end(position)) {
                    val slot = reads.slots[index]
                    held[slot] = (held[slot].toInt() or readHomes(plan, kinds, slot, state[slot])).toByte()
                }
                for (index in writes.start[position] until writes.end(position)) {
                    val slot = writes.slots[index]
                    written[slot] = true
                    held[slot] = (held[slot].toInt() or kinds.homes(slot, kinds.written(position, slot))).toByte()
                }
            }
            kinds.advance(position, state)

            if (plan.edges.raises(position)) {
                plan.edges.forEachHandler(position) { handler ->
                    if (handler.target < start || handler.target >= end) {
                        exits += handler.target
                    }
                }
            }
            if (plan.table.restartsFunction(position)) {
                plan.signature.params.types.forEachIndexed { slot, type ->
                    written[slot] = true
                    held[slot] = (held[slot].toInt() or kinds.homes(slot, SlotKindFlow.kindOf(type))).toByte()
                }
            }
        }
        for (handler in plan.edges.handlers) {
            val region = function.exceptions?.regions?.get(handler.region) ?: continue
            if (region.start.index >= end || region.end.index <= start) {
                continue
            }
            handler.payloadSlots.forEachIndexed { field, slot ->
                written[slot] = true
                held[slot] = (held[slot].toInt() or kinds.homes(slot, handler.payloadKinds[field])).toByte()
            }
            if (handler.carriesException) {
                written[handler.referenceSlot] = true
                held[handler.referenceSlot] = (held[handler.referenceSlot].toInt() or SlotKindFlow.homeBit(SlotKindFlow.OBJECT)).toByte()
            }
        }
        if (end < size && jumps.fallsThrough[end - 1]) {
            exits += end
        }

        val spills = spills(plan, exits, written, leavesAnywhere)
        val reloads = reloads(plan, start, end, entries, held, spills)
        val census = summarizer.resources(function, start, end)

        return ChunkFrame(
            exits = exits.toIntArray().also { sorted -> sorted.sort() },
            leavesAnywhere = leavesAnywhere,
            held = held,
            reloads = reloads,
            spills = spills,
            resources = census.keys,
            usesMemory = plan.memory != MemoryMode.Helper && plan.table.accesses.usesMemory(start, end, INLINE_MEMORY),
            protects = function.exceptions?.regions.orEmpty().any { region -> region.start.index < end && region.end.index > start },
        )
    }

    private fun readHomes(
        plan: FunctionPlan,
        kinds: SlotKindFlow,
        slot: Int,
        kind: Byte,
    ): Int {

        val mask = kinds.homeMask(slot)
        val objectHome = SlotKindFlow.homeBit(SlotKindFlow.OBJECT)
        if (kind == SlotKindFlow.OBJECT) {
            return objectHome
        }
        val type = declaredType(plan, slot)
        val pin = kinds.pin(slot)
        if (pin != SlotKindFlow.UNDEFINED) {
            return SlotKindFlow.homeBit(pin) or (if (type == null || type is ValueType.Reference) mask and objectHome else 0)
        }
        if (SlotKindFlow.definite(kind)) {
            return SlotKindFlow.homeBit(kind)
        }
        if (kind >= SlotKindFlow.CONFLICT_NARROW || type == null) {
            return mask
        }
        if (type is ValueType.Reference) {
            return mask and objectHome
        }

        return mask and objectHome.inv()
    }

    private fun declaredType(
        plan: FunctionPlan,
        slot: Int,
    ): ValueType? {

        val parameters = plan.frame.type.params.types
        if (slot < parameters.size) {
            return parameters[slot]
        }

        return plan.frame.localTypes[slot]
    }

    private fun spills(
        plan: FunctionPlan,
        exits: Set<Int>,
        written: BooleanArray,
        leavesAnywhere: Boolean,
    ): BooleanArray {

        val liveness = plan.liveness()
        if (liveness == null || leavesAnywhere) {
            return written
        }

        val size = plan.function.instructions.size
        val needed = LongArray(liveness.words)
        for (exit in exits) {
            if (exit < size) {
                liveness.addLiveIn(exit, needed)
            }
        }

        return BooleanArray(written.size) { slot -> written[slot] && needed.hasBit(slot) }
    }

    private fun reloads(
        plan: FunctionPlan,
        start: Int,
        end: Int,
        entries: IntArray,
        held: ByteArray,
        spills: BooleanArray,
    ): BooleanArray {

        val exit = LongArray((held.size + Long.SIZE_BITS - 1) / Long.SIZE_BITS)
        for (slot in held.indices) {
            if (spills[slot] && held[slot].toInt() != 0) {
                exit.setBit(slot)
            }
        }
        val within = plan.liveWithin(start, end, exit)
        val live = LongArray(within.words)
        for (entry in entries) within.addLiveIn(entry, live)

        return BooleanArray(held.size) { slot -> held[slot].toInt() != 0 && live.hasBit(slot) }
    }

    private companion object {
        const val LARGE_JUMP_TABLE = 1_024
        const val INLINE_MEMORY = 0
    }
}
