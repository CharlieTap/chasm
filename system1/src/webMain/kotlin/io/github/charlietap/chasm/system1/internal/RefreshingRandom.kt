package io.github.charlietap.chasm.system1.internal

import kotlin.random.Random

internal class RefreshingRandom(
    private val random: Random,
    private val session: Session,
) : Random() {

    override fun nextBits(bitCount: Int): Int {
        return refreshingMemory(session) { random.nextBits(bitCount) }
    }

    override fun nextBytes(
        array: ByteArray,
        fromIndex: Int,
        toIndex: Int,
    ): ByteArray {
        return refreshingMemory(session) { random.nextBytes(array, fromIndex, toIndex) }
    }
}
