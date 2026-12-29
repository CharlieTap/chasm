package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.failingStartModule
import io.github.charlietap.chasm.bindgen.fixture.importsModule
import io.github.charlietap.chasm.bindgen.fixture.numbersModule
import io.github.charlietap.chasm.bindgen.fixture.savesModule
import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InstantiateTest {

    @Test
    fun each_number_type_goes_in_and_out() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val i32 = instance.function("i32").apply {
            writeI32(0, Int.MIN_VALUE)
            invoke()
        }
        val i64 = instance.function("i64").apply {
            writeI64(0, Long.MIN_VALUE + 3)
            invoke()
        }
        val f32 = instance.function("f32").apply {
            writeF32(0, -1.5f)
            invoke()
        }
        val f64 = instance.function("f64").apply {
            writeF64(0, 0.1)
            invoke()
        }

        assertEquals(Int.MIN_VALUE, i32.readI32(0))
        assertEquals(Long.MIN_VALUE + 3, i64.readI64(0))
        assertEquals(-1.5f, f32.readF32(0))
        assertEquals(0.1, f64.readF64(0))
    }

    @Test
    fun several_results_come_out_in_order() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val all = instance.function("all", resultCount = 4).apply {
            writeI32(0, 7)
            writeI64(1, Long.MAX_VALUE)
            writeF32(2, 2.5f)
            writeF64(3, -0.25)
            invoke()
        }

        assertEquals(-0.25, all.readF64(0))
        assertEquals(2.5f, all.readF32(1))
        assertEquals(Long.MAX_VALUE, all.readI64(2))
        assertEquals(7, all.readI32(3))
    }

    @Test
    fun changing_the_bytes_after_the_call_starts_changes_nothing() = runTest {

        val binary = numbersModule()
        val instance = instantiate(binary, emptyList(), wasiConfig = null, stacktraces = false) { created ->
            binary.fill(0)
            created
        }

        instance.function("i32").invoke()
    }

    @Test
    fun a_missing_export_is_an_illegal_argument() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }

        assertFailsWith<IllegalArgumentException> { instance.function("missing") }
    }

    @Test
    fun bytes_that_are_not_a_module_fail_to_decode() = runTest {

        val failure = assertFailsWith<IllegalStateException> {
            instantiate(byteArrayOf(1, 2, 3), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        }

        assertTrue(failure.message.orEmpty().startsWith("Failed to decode binary"), failure.message)
    }

    @Test
    fun a_missing_import_fails_to_instantiate() = runTest {

        val failure = assertFailsWith<IllegalStateException> {
            instantiate(importsModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        }

        assertTrue(failure.message.orEmpty().startsWith("Failed to instantiate module"), failure.message)
    }

    @Test
    fun a_start_section_that_traps_fails_to_instantiate() = runTest {

        val failure = assertFailsWith<IllegalStateException> {
            instantiate(failingStartModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        }

        assertTrue(failure.message.orEmpty().startsWith("Failed to instantiate module"), failure.message)
    }

    @Test
    fun a_failing_block_closes_wasi() = runTest {

        val config = WasiConfig(preopens = listOf(PreopenDirectory("saves")), fileSystem = InMemoryFileSystem())
        val saves = mutableListOf<UnboxedCall>()
        val failure = IllegalArgumentException("block")
        val thrown = assertFailsWith<IllegalArgumentException> {
            instantiate(savesModule(), emptyList(), config, stacktraces = false) { created ->
                saves += created.function("save").apply { invoke() }
                throw failure
            }
        }

        val save = saves.single()
        val beforeClosing = save.readI32(0)
        val afterClosing = runCatching {
            save.invoke()
            save.readI32(0)
        }

        assertSame(failure, thrown)
        assertEquals(0, beforeClosing)
        assertNotEquals(0, afterClosing.getOrDefault(-1))
    }
}
