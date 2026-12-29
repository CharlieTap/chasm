package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.numbersModule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GlobalTest {

    @Test
    fun each_number_type_is_read_and_written() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val i32 = instance.global("g_i32")
        val i64 = instance.global("g_i64")
        val f32 = instance.global("g_f32")
        val f64 = instance.global("g_f64")
        val initial = listOf(i32.readI32(), i64.readI64(), f32.readF32(), f64.readF64())
        i32.writeI32(Int.MIN_VALUE)
        i64.writeI64(Long.MIN_VALUE + 3)
        f32.writeF32(-1.5f)
        f64.writeF64(0.1)

        assertEquals(listOf<Any>(1, 2L, 3.5f, 4.25), initial)
        assertEquals(Int.MIN_VALUE, i32.readI32())
        assertEquals(Long.MIN_VALUE + 3, i64.readI64())
        assertEquals(-1.5f, f32.readF32())
        assertEquals(0.1, f64.readF64())
    }

    @Test
    fun a_missing_global_fails() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }

        assertFailsWith<IllegalStateException> { instance.global("missing") }
    }
}
