package io.github.charlietap.chasm.wasi.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class LongFromHalvesTest {

    @Test
    fun `both halves of a BigInt keep every bit`() {

        val values = listOf(
            0L,
            -1L,
            Long.MIN_VALUE,
            Long.MAX_VALUE,
            0x80000000L,
            0xFFFFFFFFL,
            0x100000000L,
            -0x80000000L,
            0x7FFFFFFF80000000L,
        )

        for (value in values) {
            assertEquals(value, longFromHalves(bigInt(value.toString())))
        }
    }
}

private fun bigInt(value: String): dynamic = js("BigInt(value)")
