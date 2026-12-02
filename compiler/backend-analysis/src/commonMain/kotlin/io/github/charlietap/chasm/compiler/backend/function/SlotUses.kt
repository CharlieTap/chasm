package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.loopCrossings

@InternalChasmApi
class SlotUses internal constructor(
    private val weights: IntArray,
    private val readFirst: BooleanArray,
) {

    fun weight(slot: Int): Int {
        return weights[slot]
    }

    fun readBeforeWritten(slot: Int): Boolean {
        return readFirst[slot]
    }
}

internal fun slotUses(plan: FunctionPlan): SlotUses {

    val table = plan.table
    val frameSlots = plan.frame.frameSlots
    val parameterCount = plan.frame.type.params.types.size
    val depths = loopCrossings(table.jumps)
    val weights = IntArray(frameSlots)
    val reads = table.reads
    val writes = table.writes

    for (position in plan.function.instructions.indices) {
        val weight = DEPTH_WEIGHTS[minOf(depths[position], MAX_DEPTH)]
        for (index in reads.start[position] until reads.end(position)) {
            weights[reads.slots[index]] = saturatingAdd(weights[reads.slots[index]], weight)
        }
        for (index in writes.start[position] until writes.end(position)) {
            weights[writes.slots[index]] = saturatingAdd(weights[writes.slots[index]], weight)
        }
    }

    val liveness = plan.liveness()
    val readFirst = if (liveness == null || plan.function.instructions.isEmpty()) {
        BooleanArray(frameSlots) { slot -> slot >= parameterCount }
    } else {
        val entry = LongArray(liveness.words)
        liveness.addLiveIn(0, entry)
        BooleanArray(frameSlots) { slot -> slot >= parameterCount && entry.hasBit(slot) }
    }

    return SlotUses(weights, readFirst)
}

private fun saturatingAdd(
    total: Int,
    weight: Int,
): Int {
    return if (total > Int.MAX_VALUE - weight) Int.MAX_VALUE else total + weight
}

private const val MAX_DEPTH = 4

private val DEPTH_WEIGHTS = intArrayOf(1, 8, 64, 512, 4_096)
