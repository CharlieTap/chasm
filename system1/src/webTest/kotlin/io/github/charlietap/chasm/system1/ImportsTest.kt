package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.fixture.addImport
import io.github.charlietap.chasm.system1.fixture.addsOneToYieldGuest
import io.github.charlietap.chasm.system1.fixture.callExport
import io.github.charlietap.chasm.system1.fixture.callImport
import io.github.charlietap.chasm.system1.fixture.clockReadTraps
import io.github.charlietap.chasm.system1.fixture.exportTraps
import io.github.charlietap.chasm.system1.fixture.instance
import io.github.charlietap.chasm.system1.fixture.instanceWithMemory
import io.github.charlietap.chasm.system1.fixture.instantiates
import io.github.charlietap.chasm.system1.fixture.memoryText
import io.github.charlietap.chasm.system1.fixture.memoryWord
import io.github.charlietap.chasm.system1.fixture.overflowStack
import io.github.charlietap.chasm.system1.fixture.overflowsGuest
import io.github.charlietap.chasm.system1.fixture.pollsStdoutGuest
import io.github.charlietap.chasm.system1.fixture.randomGuest
import io.github.charlietap.chasm.system1.fixture.randomInStartSectionGuest
import io.github.charlietap.chasm.system1.fixture.writeMemoryWord
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ImportsTest {

    @Test
    fun `a call before the instance exists fails and leaves the imports usable`() = runTest {

        lateinit var instance: JsAny
        val imports = wasi().expect("wasi").imports { instance }

        val instantiated = instantiates(randomInStartSectionGuest(), imports)
        instance = instance(randomGuest(), imports)

        assertFalse(instantiated)
        assertEquals(Errno.SUCCESS.code, callExport(instance, "random"))
    }

    @Test
    fun `an app adds an import of its own`() = runTest {

        lateinit var instance: JsAny
        val imports = wasi().expect("wasi").imports { instance }
        addImport(imports, "app", "add_one") { value -> value + 1 }

        instance = instance(addsOneToYieldGuest(), imports)

        assertEquals(1, callExport(instance, "run"))
    }

    @Test
    fun `an app replaces a WASI import`() = runTest {

        lateinit var instance: JsAny
        val imports = wasi().expect("wasi").imports { instance }
        addImport(imports, "app", "add_one") { value -> value + 1 }
        addImport(imports, "wasi_snapshot_preview1", "sched_yield") { 41 }

        instance = instance(addsOneToYieldGuest(), imports)

        assertEquals(42, callExport(instance, "run"))
    }

    @Test
    fun `a clock that calls back into WASI is refused and later calls work`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        lateinit var imports: JsAny
        val clock = WasiClock { callImport(imports, "args_sizes_get", 0, 4).toLong() }
        imports = wasi(WasiConfig(realtime = clock)).expect("wasi").imports { instance }

        val refused = clockReadTraps(imports)
        val later = callImport(imports, "args_sizes_get", 0, 4)

        assertTrue(refused)
        assertEquals(Errno.SUCCESS.code, later)
    }

    @Test
    fun `the arguments of the config reach the guest`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi(WasiConfig(arguments = listOf("wc", "notes.txt"))).expect("wasi").imports { instance }

        val sizes = callImport(imports, "args_sizes_get", 0, 4)
        val written = callImport(imports, "args_get", 16, 64)

        assertEquals(Errno.SUCCESS.code, sizes)
        assertEquals(Errno.SUCCESS.code, written)
        assertEquals(2, memoryWord(instance, 0))
        assertEquals(13, memoryWord(instance, 4))
        assertEquals(listOf(64, 67), listOf(memoryWord(instance, 16), memoryWord(instance, 20)))
        assertEquals("notes.txt", memoryText(instance, 67, 9))
    }

    @Test
    fun `a sleep is refused because the page cannot wait`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi().expect("wasi").imports { instance }
        writeMemoryWord(instance, 16, 1)
        writeMemoryWord(instance, 24, 1_000_000)

        val polled = callImport(imports, "poll_oneoff", 0, 64, 1, 128)

        assertEquals(Errno.NOTSUP.code, polled)
    }

    @Test
    fun `a read that would wait answers again`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi(WasiConfig(stdin = WasiInput.Pipe(WasiPipe()))).expect("wasi").imports { instance }
        writeMemoryWord(instance, 0, 64)
        writeMemoryWord(instance, 4, 16)

        val read = callImport(imports, "fd_read", 0, 0, 1, 8)

        assertEquals(Errno.AGAIN.code, read)
    }

    @Test
    fun `a write that would wait answers again`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val stdout = WasiPipe(capacity = 16)
        val imports = wasi(WasiConfig(stdout = WasiOutput.Pipe(stdout))).expect("wasi").imports { instance }
        writeMemoryWord(instance, 0, 64)
        writeMemoryWord(instance, 4, 16)

        val filled = callImport(imports, "fd_write", 1, 0, 1, 8)
        val refused = callImport(imports, "fd_write", 1, 0, 1, 8)

        assertEquals(Errno.SUCCESS.code, filled)
        assertEquals(Errno.AGAIN.code, refused)
    }

    @Test
    fun `inherited output is ready to be written`() = runTest {

        val wasi = wasi(WasiConfig(stdout = WasiOutput.Inherited)).expect("wasi")

        val result = wasi.start(instance(pollsStdoutGuest(), wasi))

        assertEquals(WasiResult.Success(0), result)
    }

    @Test
    fun `inherited input is closed`() = runTest {

        val instance = instanceWithMemory(pages = 1)
        val imports = wasi(WasiConfig(stdin = WasiInput.Inherited)).expect("wasi").imports { instance }
        writeMemoryWord(instance, 0, 64)
        writeMemoryWord(instance, 4, 16)
        writeMemoryWord(instance, 8, -1)

        val read = callImport(imports, "fd_read", 0, 0, 1, 8)

        assertEquals(Errno.SUCCESS.code, read)
        assertEquals(0, memoryWord(instance, 8))
    }

    @Test
    fun `a stack overflow inside a call leaves the Wasi usable`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(overflowsGuest(), wasi)

        val trapped = List(32) { framesAbove ->
            overflowStack(instance, framesAbove)
            exportTraps(instance, "yield")
        }

        assertFalse(true in trapped, trapped.toString())
    }
}
