package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.setBit

@InternalChasmApi
class SlotSet internal constructor(
    internal val bits: LongArray,
) {

    val size: Int
        get() {
            return bits.sumOf { word -> word.countOneBits() }
        }

    fun isEmpty(): Boolean {
        return bits.all { word -> word == 0L }
    }

    operator fun contains(slot: Int): Boolean {
        return bits.hasBit(slot)
    }

    operator fun minus(other: SlotSet): SlotSet {
        return combine(other) { word, removed -> word and removed.inv() }
    }

    infix fun union(other: SlotSet): SlotSet {
        return combine(other) { word, added -> word or added }
    }

    infix fun intersect(other: SlotSet): SlotSet {
        return combine(other) { word, kept -> word and kept }
    }

    fun toList(): List<Int> {

        val slots = ArrayList<Int>(size)
        bits.forEachIndexed { index, word ->
            var remaining = word
            while (remaining != 0L) {
                slots += index * Long.SIZE_BITS + remaining.countTrailingZeroBits()
                remaining = remaining and (remaining - 1)
            }
        }

        return slots
    }

    override fun equals(other: Any?): Boolean {
        return other is SlotSet && bits.contentEquals(other.bits)
    }

    override fun hashCode(): Int {
        return bits.contentHashCode()
    }

    override fun toString(): String {
        return toList().toString()
    }

    private inline fun combine(
        other: SlotSet,
        operation: (Long, Long) -> Long,
    ): SlotSet {
        return SlotSet(LongArray(bits.size) { word -> operation(bits[word], other.bits[word]) })
    }

    companion object {

        fun of(
            slots: Int,
            includes: (Int) -> Boolean,
        ): SlotSet {

            val bits = LongArray((slots + Long.SIZE_BITS - 1) / Long.SIZE_BITS)
            for (slot in 0 until slots) {
                if (includes(slot)) {
                    bits.setBit(slot)
                }
            }

            return SlotSet(bits)
        }
    }
}
