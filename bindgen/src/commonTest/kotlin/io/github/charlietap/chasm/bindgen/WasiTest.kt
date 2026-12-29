package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.savesModule
import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class WasiTest {

    @Test
    fun a_module_writes_a_file() = runTest {

        val files = InMemoryFileSystem()
        val config = WasiConfig(preopens = listOf(PreopenDirectory("saves")), fileSystem = files)
        val instance = instantiate(savesModule(), emptyList(), config, stacktraces = false) { created -> created }
        val save = instance.function("save").apply { invoke() }

        assertEquals(0, save.readI32(0))
        assertEquals("saved", files.readFile("saves/save.dat")?.decodeToString())
    }

    @Test
    fun the_exit_code_is_set_once_the_module_exits() = runTest {

        val instance = instantiate(savesModule(), emptyList(), WasiConfig(), stacktraces = false) { created -> created }
        val before = instance.exitCode
        val quit = instance.function("quit").apply { writeI32(0, 3) }

        assertFailsWith<IllegalStateException> { quit.invoke() }
        assertNull(before)
        assertEquals(3, instance.exitCode)
    }
}
