package io.github.charlietap.chasm.wasi.internal

import kotlin.random.Random

internal class SystemRandom : Random() {

    override fun nextBits(bitCount: Int): Int {

        val bytes = ByteArray(Int.SIZE_BYTES)
        fillWithEntropy(bytes, 0, bytes.size)
        val bits = bytes.fold(0) { bits, byte -> bits shl Byte.SIZE_BITS or (byte.toInt() and 0xFF) }

        return if (bitCount == 0) 0 else bits ushr (Int.SIZE_BITS - bitCount)
    }

    override fun nextBytes(
        array: ByteArray,
        fromIndex: Int,
        toIndex: Int,
    ): ByteArray {
        fillWithEntropy(array, fromIndex, toIndex)
        return array
    }
}

internal expect fun fillWithEntropy(
    destination: ByteArray,
    start: Int,
    end: Int,
)
