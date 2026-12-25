package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.fixture.callExport
import io.github.charlietap.chasm.system1.fixture.catchesExitGuest
import io.github.charlietap.chasm.system1.fixture.clockAndRandomGuest
import io.github.charlietap.chasm.system1.fixture.clockGuest
import io.github.charlietap.chasm.system1.fixture.exitGuest
import io.github.charlietap.chasm.system1.fixture.exportTraps
import io.github.charlietap.chasm.system1.fixture.instance
import io.github.charlietap.chasm.system1.fixture.randomGuest
import io.github.charlietap.chasm.system1.fixture.returnGuest
import io.github.charlietap.chasm.system1.fixture.trapGuest
import io.github.charlietap.chasm.system1.fixture.yieldGuest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartTest {

    @Test
    fun `start returns the code the guest passed to proc_exit`() = runTest {

        val wasi = wasi().expect("wasi")

        val result = wasi.start(instance(exitGuest(), wasi))

        assertEquals(WasiResult.Success(7), result)
        assertEquals(7, wasi.exitCode)
    }

    @Test
    fun `start returns 0 when the guest returns`() = runTest {

        val wasi = wasi().expect("wasi")

        val result = wasi.start(instance(returnGuest(), wasi))

        assertEquals(WasiResult.Success(0), result)
        assertNull(wasi.exitCode)
    }

    @Test
    fun `start returns a trap as the error`() = runTest {

        val wasi = wasi().expect("wasi")

        val result = wasi.start(instance(trapGuest(), wasi))

        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertTrue("unreachable" in result.error.message, result.error.message)
    }

    @Test
    fun `a module without _start is an error that leaves the Wasi usable`() = runTest {

        val wasi = wasi().expect("wasi")

        val missing = wasi.start(instance(randomGuest(), wasi))
        val started = wasi.start(instance(exitGuest(), wasi))

        assertIs<WasiResult.Error<StartError>>(missing)
        assertIs<StartError.MissingStart>(missing.error)
        assertEquals(WasiResult.Success(7), started)
    }

    @Test
    fun `a second start throws`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(returnGuest(), wasi)

        val _ = wasi.start(instance)

        assertFailsWith<IllegalStateException> { wasi.start(instance) }
    }

    @Test
    fun `a call after the guest exited traps`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(yieldGuest(), wasi)

        val before = exportTraps(instance, "yield")
        val _ = wasi.start(instance)
        val after = exportTraps(instance, "yield")

        assertFalse(before)
        assertTrue(after)
        assertEquals(7, wasi.exitCode)
    }

    @Test
    fun `a guest cannot catch its own exit under start`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(catchesExitGuest(), wasi)

        val result = wasi.start(instance)

        assertEquals(WasiResult.Success(7), result)
        assertEquals(0, callExport(instance, "continued"))
    }

    @Test
    fun `a guest cannot catch its own exit in a call of its export`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(catchesExitGuest(), wasi)

        val trapped = exportTraps(instance, "leave")

        assertTrue(trapped)
        assertEquals(7, wasi.exitCode)
        assertEquals(0, callExport(instance, "continued"))
    }

    @Test
    fun `a cancelled coroutine never enters the guest`() = runTest {

        val wasi = wasi().expect("wasi")
        val instance = instance(exitGuest(), wasi)

        val running = launch {
            cancel()
            assertFailsWith<CancellationException> { wasi.start(instance) }
        }
        running.join()

        assertNull(wasi.exitCode)
    }

    @Test
    fun `a coroutine cancelled while the guest runs ends it at its next call`() = runTest {

        val running = launch {
            val config = WasiConfig(
                realtime = {
                    cancel()
                    42
                },
            )
            val wasi = wasi(config).expect("wasi")
            val instance = instance(clockGuest(), wasi)

            assertFailsWith<CancellationException> { wasi.start(instance) }
            assertNull(wasi.exitCode)
        }
        running.join()

        assertTrue(running.isCancelled)
    }

    @Test
    fun `the guest reads the clock of the config`() = runTest {

        val wasi = wasi(WasiConfig(realtime = { 42 })).expect("wasi")

        val result = wasi.start(instance(clockGuest(), wasi))

        assertEquals(WasiResult.Success(42), result)
    }

    @Test
    fun `a failing clock is named in the error`() = runTest {

        val clock = object : WasiClock {

            override val resolution = 5L

            override fun nanoseconds(): Long {
                error("the clock stopped")
            }
        }
        val wasi = wasi(WasiConfig(realtime = clock)).expect("wasi")

        val result = wasi.start(instance(clockAndRandomGuest(), wasi))

        assertIs<WasiResult.Error<StartError>>(result)
        assertIs<StartError.Trapped>(result.error)
        assertTrue("the clock stopped" in result.error.message, result.error.message)
    }
}
