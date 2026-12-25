package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.fixture.addImport
import io.github.charlietap.chasm.system1.fixture.callExport
import io.github.charlietap.chasm.system1.fixture.callsBackGuest
import io.github.charlietap.chasm.system1.fixture.echoGuest
import io.github.charlietap.chasm.system1.fixture.exportTraps
import io.github.charlietap.chasm.system1.fixture.instance
import io.github.charlietap.chasm.system1.fixture.pollsInputOrTimeoutGuest
import io.github.charlietap.chasm.system1.fixture.readToEnd
import io.github.charlietap.chasm.system1.fixture.startAgain
import io.github.charlietap.chasm.system1.fixture.threeSleepsGuest
import io.github.charlietap.chasm.system1.fixture.waitingReaderGuest
import io.github.charlietap.chasm.system1.fixture.withoutWaiting
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.js.JsAny
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

class WaitingTest {

    @Test
    fun `a sleeping guest sleeps for as long as it asked`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(threeSleepsGuest(), wasi)

        val (result, elapsed) = measureTimedValue { wasi.start(instance) }

        assertEquals(WasiResult.Success(0), result)
        assertTrue(elapsed >= 55.milliseconds, elapsed.toString())
        assertTrue(elapsed < 1000.milliseconds, elapsed.toString())
    }

    @Test
    fun `a guest echoes its input through two small pipes`() = runTest {

        val stdin = WasiPipe(capacity = 16)
        val stdout = WasiPipe(capacity = 16)
        val config = WasiConfig(stdin = WasiInput.Pipe(stdin), stdout = WasiOutput.Pipe(stdout))
        val wasi = wasi(config).expect("wasi")
        val instance = instance(echoGuest(), wasi)
        val source = ByteArray(4096) { index -> (index % 251).toByte() }

        launch {
            val _ = stdin.write(source)
            stdin.close()
        }
        val echoed = async { stdout.readToEnd() }
        val result = wasi.start(instance)
        wasi.close()
        val output = echoed.await()

        assertEquals(WasiResult.Success(0), result)
        assertContentEquals(source, output)
    }

    @Test
    fun `a poll with a timeout ends when input arrives`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        val instance = instance(pollsInputOrTimeoutGuest(), wasi)

        val running = async { wasi.start(instance) }
        yield()
        val _ = stdin.write(byteArrayOf(65))
        val result = running.await()

        assertEquals(WasiResult.Success(0), result)
        assertEquals(1, callExport(instance, "eventType"))
    }

    @Test
    fun `one instance is called directly then started then called directly`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val before = callExport(instance, "read")
        val running = async { wasi.start(instance) }
        yield()
        val _ = stdin.write(byteArrayOf(65))
        val started = running.await()
        val after = callExport(instance, "read")

        assertEquals(Errno.AGAIN.code, before)
        assertEquals(WasiResult.Success(0), started)
        assertEquals(Errno.SUCCESS.code, callExport(instance, "answer"))
        assertEquals(65, callExport(instance, "byte"))
        assertEquals(Errno.AGAIN.code, after)
    }

    @Test
    fun `a call made while the guest waits traps and leaves the wait alone`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val running = async { wasi.start(instance) }
        yield()
        val yieldTrapped = exportTraps(instance, "yield")
        val readTrapped = exportTraps(instance, "read")
        val _ = stdin.write(byteArrayOf(65))
        val result = running.await()

        assertTrue(yieldTrapped)
        assertTrue(readTrapped)
        assertEquals(WasiResult.Success(0), result)
        assertEquals(65, callExport(instance, "byte"))
    }

    @Test
    fun `a second start while the guest waits throws`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val running = async { wasi.start(instance) }
        yield()
        val refused = assertFailsWith<IllegalStateException> { wasi.start(instance) }
        val overlapped: JsAny? = startAgain(instance(threeSleepsGuest(), wasi)).await()
        val _ = stdin.write(byteArrayOf(65))
        val result = running.await()

        assertEquals("a Wasi runs one guest once", refused.message)
        assertNotNull(overlapped)
        assertEquals(WasiResult.Success(0), result)
        assertEquals(65, callExport(instance, "byte"))
    }

    @Test
    fun `a trap after a wait is not blamed on a call refused during it`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val running = async { wasi.start(instance) }
        yield()
        val refused = exportTraps(instance, "read")
        val _ = stdin.write("T".encodeToByteArray())
        val result = running.await()

        assertTrue(refused)
        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertTrue("unreachable" in result.error.message, result.error.message)
        assertFalse("in progress" in result.error.message, result.error.message)
    }

    @Test
    fun `cancelling start ends a guest that waits inside a catch`() = runTest {

        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(WasiPipe()))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val running = launch {
            assertFailsWith<CancellationException> { wasi.start(instance) }
        }
        yield()
        running.cancelAndJoin()

        assertEquals(0, callExport(instance, "continued"))
        assertTrue(exportTraps(instance, "read"))
    }

    @Test
    fun `closing the Wasi ends a guest that waits inside a catch`() = runTest {

        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(WasiPipe()))).expect("wasi")
        val instance = instance(waitingReaderGuest(), wasi)

        val running = async {
            assertFailsWith<CancellationException> { wasi.start(instance) }
        }
        yield()
        wasi.close()
        val _ = running.await()

        assertEquals(0, callExport(instance, "continued"))
        assertTrue(isActive)
    }

    @Test
    fun `a wait below a function of the app is a trap that takes no input`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        lateinit var instance: JsAny
        val imports = wasi.imports { instance }
        addImport(imports, "app", "call_back") { _ -> callExport(instance, "read") }
        instance = instance(callsBackGuest(), imports)

        val result = wasi.start(instance)
        val _ = stdin.write(byteArrayOf(65))
        val first = callExport(instance, "read")
        val second = callExport(instance, "read")

        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertEquals(Errno.SUCCESS.code, first)
        assertEquals(Errno.AGAIN.code, second)
    }

    @Test
    fun `input that arrives as a wait below a function of the app fails is left for the next read`() = runTest {

        val stdin = WasiPipe()
        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(stdin))).expect("wasi")
        lateinit var instance: JsAny
        val imports = wasi.imports { instance }
        addImport(imports, "app", "call_back") { _ -> callExport(instance, "read") }
        instance = instance(callsBackGuest(), imports)

        val running = async { wasi.start(instance) }
        yield()
        val _ = stdin.write(byteArrayOf(65))
        val result = running.await()
        yield()
        yield()
        val first = callExport(instance, "read")
        val second = callExport(instance, "read")

        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertEquals(Errno.SUCCESS.code, first)
        assertEquals(Errno.AGAIN.code, second)
    }

    @Test
    fun `a Wasi stays usable long after a wait below a function of the app fails`() = runTest {

        val wasi = wasi(WasiConfig(stdin = WasiInput.Pipe(WasiPipe()))).expect("wasi")
        lateinit var instance: JsAny
        val imports = wasi.imports { instance }
        addImport(imports, "app", "call_back") { _ -> callExport(instance, "read") }
        instance = instance(callsBackGuest(), imports)

        val _ = wasi.start(instance)
        yield()
        yield()
        val answer = callExport(instance, "read")

        assertEquals(Errno.AGAIN.code, answer)
    }

    @Test
    fun `a browser that cannot wait answers again under start`() = runTest {

        val wasi = withoutWaiting {
            wasi(WasiConfig(stdin = WasiInput.Pipe(WasiPipe()))).expect("wasi")
        }
        val instance = instance(waitingReaderGuest(), wasi)

        val result = wasi.start(instance)

        assertEquals(WasiResult.Success(0), result)
        assertEquals(Errno.AGAIN.code, callExport(instance, "answer"))
    }
}
