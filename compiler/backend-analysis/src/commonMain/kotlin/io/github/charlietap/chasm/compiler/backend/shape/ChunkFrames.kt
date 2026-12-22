package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class ChunkFrame(
    val held: ByteArray,
    val paths: Sequence<ChunkPaths>,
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
        val frameSlots = plan.frame.frameSlots
        val kinds = plan.kinds(FrameEntry.Restored)

        val held = ByteArray(frameSlots)
        val state = kinds.workingKinds(frameSlots)
        val sequence = ByteArray(frameSlots)
        val reads = plan.table.reads
        val writes = plan.table.writes

        for (position in start until end) {

            val instruction = function.instructions[position]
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
                    held[slot] = (held[slot].toInt() or kinds.homes(slot, kinds.kindOfWrite(index))).toByte()
                }
            }
            kinds.advance(position, state)

            if (plan.table.restartsFunction(position)) {
                plan.signature.params.types.forEachIndexed { slot, type ->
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
                held[slot] = (held[slot].toInt() or kinds.homes(slot, handler.payloadKinds[field])).toByte()
            }
            if (handler.carriesException) {
                held[handler.referenceSlot] = (held[handler.referenceSlot].toInt() or SlotKindFlow.homeBit(SlotKindFlow.OBJECT)).toByte()
            }
        }

        return ChunkFrame(
            held = held,
            paths = paths(plan, start, end, entries, held),
            resources = summarizer.resources(function, start, end).keys,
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

    private fun paths(
        plan: FunctionPlan,
        start: Int,
        end: Int,
        entries: IntArray,
        held: ByteArray,
    ): Sequence<ChunkPaths> {

        val slots = SlotSet.of(held.size) { slot -> held[slot].toInt() != 0 }

        return sequence {
            val planner = ChunkPathPlanner(plan, limits, start, end, entries, slots)
            yield(planner.separate())
            yield(planner.shared())
        }
    }

    private companion object {
        const val INLINE_MEMORY = 0
    }
}
