package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.callbackModule
import io.github.charlietap.chasm.bindgen.fixture.importsModule
import io.github.charlietap.chasm.bindgen.fixture.numbersModule
import io.github.charlietap.chasm.bindgen.fixture.referencesModule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FunctionImportTest {

    @Test
    fun each_type_goes_in_and_out() = runTest {

        val marker = Marker("kept")
        val received = mutableListOf<Any?>()
        val imports = listOf(
            FunctionImport("env", "i32") { call ->
                received += call.readI32(0)
                call.writeI32(0, Int.MAX_VALUE)
            },
            FunctionImport("env", "i64") { call ->
                received += call.readI64(0)
                call.writeI64(0, Long.MAX_VALUE)
            },
            FunctionImport("env", "f32") { call ->
                received += call.readF32(0)
                call.writeF32(0, 2.5f)
            },
            FunctionImport("env", "f64") { call ->
                received += call.readF64(0)
                call.writeF64(0, 0.2)
            },
            FunctionImport("env", "reference") { call ->
                received += call.readReference(0)
                call.writeReference(0, null)
            },
            FunctionImport("env", "swap") { call ->
                received.add(call.readI32(0) to call.readI64(1))
                call.writeI64(0, 9L)
                call.writeI32(1, 8)
            },
        )
        val instance = instantiate(importsModule(), imports, wasiConfig = null, stacktraces = false) { created -> created }
        val i32 = instance.function("i32").apply {
            writeI32(0, -1)
            invoke()
        }
        val i64 = instance.function("i64").apply {
            writeI64(0, -2L)
            invoke()
        }
        val f32 = instance.function("f32").apply {
            writeF32(0, -3.5f)
            invoke()
        }
        val f64 = instance.function("f64").apply {
            writeF64(0, -0.1)
            invoke()
        }
        val reference = instance.function("reference").apply {
            writeReference(0, marker)
            invoke()
        }
        val swap = instance.function("swap", resultCount = 2).apply {
            writeI32(0, 5)
            writeI64(1, 6L)
            invoke()
        }

        assertEquals(listOf<Any?>(-1, -2L, -3.5f, -0.1, marker, 5 to 6L), received)
        assertEquals(Int.MAX_VALUE, i32.readI32(0))
        assertEquals(Long.MAX_VALUE, i64.readI64(0))
        assertEquals(2.5f, f32.readF32(0))
        assertEquals(0.2, f64.readF64(0))
        assertNull(reference.readReference(0))
        assertEquals(9L, swap.readI64(0))
        assertEquals(8, swap.readI32(1))
    }

    @Test
    fun references_come_back_equal() = runTest {

        val marker = Marker("kept")
        val instance = instantiate(referencesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val echo = instance.function("echo").apply {
            writeReference(0, marker)
            invoke()
        }
        val box = instance.function("box").apply {
            writeI32(0, 42)
            invoke()
        }
        val unbox = instance.function("unbox").apply {
            writeReference(0, box.readReference(0))
            invoke()
        }

        assertEquals<Any?>(marker, echo.readReference(0))
        assertEquals(42, unbox.readI32(0))
    }

    @Test
    fun an_import_the_module_does_not_ask_for_is_skipped() = runTest {

        val unused = FunctionImport("env", "unused") { _ -> error("never called") }
        val instance = instantiate(numbersModule(), listOf(unused), wasiConfig = null, stacktraces = false) { created -> created }

        instance.function("i32").invoke()
    }

    @Test
    fun a_failure_in_an_import_comes_out_as_the_same_object() = runTest {

        val failure = NoSuchElementException("no such level")
        val ask = FunctionImport("env", "ask") { _ -> throw failure }
        val instance = instantiate(callbackModule(), listOf(ask), wasiConfig = null, stacktraces = false) { created -> created }
        val outer = instance.function("outer")
        val thrown = assertFailsWith<NoSuchElementException> { outer.invoke() }
        val again = assertFailsWith<NoSuchElementException> { outer.invoke() }

        assertSame(failure, thrown)
        assertSame(failure, again)
    }

    @Test
    fun a_trap_names_the_function() = runTest {

        val instance = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val failure = assertFailsWith<IllegalStateException> { instance.function("trap").invoke() }

        assertTrue(failure.message.orEmpty().startsWith("Failed to invoke function trap"), failure.message)
    }

    @Test
    fun an_import_can_call_back_into_the_instance() = runTest {

        val instances = mutableListOf<ModuleInstance>()
        val ask = FunctionImport("env", "ask") { call ->

            val value = call.readI32(0)
            val function = if (value > 0) "outer" else "double"
            val nested = instances.single().function(function).apply {
                writeI32(0, value - 1)
                invoke()
            }

            call.writeI32(0, nested.readI32(0) + value)
        }
        val instance = instantiate(callbackModule(), listOf(ask), wasiConfig = null, stacktraces = false) { created ->
            instances += created
            created
        }
        val outer = instance.function("outer").apply {
            writeI32(0, 2)
            invoke()
        }

        assertEquals(4, outer.readI32(0))
    }
}

private data class Marker(
    val name: String,
)
