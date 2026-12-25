package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.instanceWithoutMemory
import kotlin.js.js
import kotlin.test.Test
import kotlin.test.assertEquals

class LongImportsTest {

    @Test
    fun `every bit of an i64 reaches the call`() {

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
        val received = ArrayList<Long>()
        val functions = newImportObject()
        val guard = newMemoryGuard(
            findInstance = { instanceWithoutMemory() },
            refresh = {},
            recordFailure = { _, _ -> },
            trap = trapFunction(),
        )
        register(functions, guard, "receive") { _: Int, value: Long ->
            received.add(value)
            0
        }

        for (value in values) {
            receive(functions, value.toString())
        }

        assertEquals(values, received)
    }
}

private fun receive(
    functions: ImportObject,
    value: String,
): Unit = js("{ functions.receive(0, BigInt(value)); }")
