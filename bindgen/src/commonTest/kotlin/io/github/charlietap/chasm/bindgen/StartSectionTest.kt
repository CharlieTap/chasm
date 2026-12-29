package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.bootModule
import io.github.charlietap.chasm.bindgen.fixture.quietStartModule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StartSectionTest {

    @Test
    fun an_import_called_by_a_start_section_fails_with_its_name() = runTest {

        val log = FunctionImport("env", "log") { _ -> }
        val failure = assertFailsWith<IllegalStateException> {
            instantiate(bootModule(), listOf(log), wasiConfig = null, stacktraces = false) { created -> created }
        }

        assertEquals(
            "The module's start section called the import env.log. An import can only be called once the module is instantiated",
            failure.message,
        )
    }

    @Test
    fun a_start_section_that_calls_no_import_works() = runTest {

        val calls = mutableListOf<String>()
        val log = FunctionImport("env", "log") { _ -> calls += "log" }
        val instance = instantiate(quietStartModule(), listOf(log), wasiConfig = null, stacktraces = false) { created -> created }
        val ready = instance.function("ready").apply { invoke() }

        assertEquals(1, ready.readI32(0))
        assertEquals(listOf("log"), calls)
    }
}
