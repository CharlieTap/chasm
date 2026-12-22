package io.github.charlietap.chasm.system1.fixture

import kotlin.random.Random

internal fun onesRandom(): Random {
    return OnesRandom()
}

private class OnesRandom : Random() {

    override fun nextBits(bitCount: Int): Int {
        return -1 ushr (Int.SIZE_BITS - bitCount)
    }
}
