package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.echoGuest
import io.github.charlietap.chasm.system1.fixture.guest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.sleepGuest
import io.github.charlietap.chasm.system1.fixture.spinGuest
import io.github.charlietap.chasm.system1.fixture.yieldGuest
import io.github.charlietap.chasm.wasi.WasiInput
import io.github.charlietap.chasm.wasi.WasiPipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

class CancellationTest {

    @Test
    fun `a guest asleep in poll_oneoff stops`() = guestTest(sleepGuest()) { guest ->
        assertFailsWith<TimeoutCancellationException> {
            withContext(Dispatchers.Default) {
                withTimeout(50.milliseconds) { guest.wasi.start(guest.instance) }
            }
        }
    }

    @Test
    fun `a guest waiting on an empty pipe stops`() = guestTest(
        bytes = echoGuest(),
        config = { WasiConfig(stdin = WasiInput.Pipe(WasiPipe())) },
    ) { guest ->
        assertFailsWith<TimeoutCancellationException> {
            withContext(Dispatchers.Default) {
                withTimeout(50.milliseconds) { guest.wasi.start(guest.instance) }
            }
        }
    }

    @Test
    fun `a guest in a compute loop stops when the store has interrupts`() = guestTest(
        bytes = spinGuest(),
        runtimeConfig = RuntimeConfig(interrupts = true),
    ) { guest ->
        assertFailsWith<TimeoutCancellationException> {
            withContext(Dispatchers.Default) {
                withTimeout(50.milliseconds) { guest.wasi.start(guest.instance) }
            }
        }
    }

    @Test
    fun `a cancel before start never enters the guest`() = guestTest(yieldGuest()) { guest ->

        val cancelled = async {
            coroutineContext.cancel()
            guest.wasi.start(guest.instance)
        }

        assertFailsWith<CancellationException> { cancelled.await() }
        assertNull(guest.wasi.exitCode)
        assertIs<ChasmResult.Error<*>>(function(guest.instance, "yield")())
    }

    @Test
    fun `no WASI call works after a cancel`() = guestTest(sleepGuest()) { guest ->

        assertFailsWith<TimeoutCancellationException> {
            withContext(Dispatchers.Default) {
                withTimeout(50.milliseconds) { guest.wasi.start(guest.instance) }
            }
        }

        assertIs<ChasmResult.Error<*>>(function(guest.instance, "_start")())
    }

    @Test
    fun `compute loops that hold every thread of their dispatcher stop`() = guestTest(
        bytes = spinGuest(),
        runtimeConfig = RuntimeConfig(interrupts = true),
    ) { guest ->

        val guests = List(64) { guest(guest.engine, spinGuest(), runtimeConfig = RuntimeConfig(interrupts = true)) }
        val running = guests.map { spinning ->
            async(Dispatchers.Default) { spinning.wasi.start(spinning.instance, Dispatchers.Default) }
        }
        withContext(Dispatchers.Unconfined) { delay(50) }
        running.forEach { start -> start.cancel() }

        for (start in running) {
            assertFailsWith<CancellationException> { start.await() }
        }
    }
}
