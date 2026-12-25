package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.clockGuest
import io.github.charlietap.chasm.system1.fixture.exitGuest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.returnGuest
import io.github.charlietap.chasm.system1.fixture.trapGuest
import io.github.charlietap.chasm.system1.fixture.yieldGuest
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class StartTest {

    @Test
    fun `start returns the code the guest passed to proc_exit`() = guestTest(exitGuest()) { guest ->

        val result = guest.wasi.start(guest.store, guest.instance)

        assertEquals(ChasmResult.Success(7), result)
        assertEquals(7, guest.wasi.exitCode)
    }

    @Test
    fun `start returns 0 when the guest returns`() = guestTest(returnGuest()) { guest ->

        val result = guest.wasi.start(guest.store, guest.instance)

        assertEquals(ChasmResult.Success(0), result)
        assertNull(guest.wasi.exitCode)
    }

    @Test
    fun `start returns a trap as the error`() = guestTest(trapGuest()) { guest ->

        val result = guest.wasi.start(guest.store, guest.instance)

        assertIs<ChasmResult.Error<*>>(result)
    }

    @Test
    fun `a second start throws`() = guestTest(returnGuest()) { guest ->

        val _ = guest.wasi.start(guest.store, guest.instance)

        assertFailsWith<IllegalStateException> { guest.wasi.start(guest.store, guest.instance) }
    }

    @Test
    fun `a call after the guest exited traps`() = guestTest(yieldGuest()) { guest ->

        val before = function(guest.instance, "yield")()
        val _ = guest.wasi.start(guest.store, guest.instance)
        val after = function(guest.instance, "yield")()

        assertIs<ChasmResult.Success<*>>(before)
        assertIs<ChasmResult.Error<*>>(after)
        assertEquals(7, guest.wasi.exitCode)
    }

    @Test
    fun `a context that holds a job throws`() = guestTest(returnGuest()) { guest ->
        assertFailsWith<IllegalArgumentException> { guest.wasi.start(guest.store, guest.instance, Job()) }
    }

    @Test
    fun `the guest reads the clock of the config`() = guestTest(
        bytes = clockGuest(),
        config = { WasiConfig(realtime = { 42 }) },
    ) { guest ->

        val result = guest.wasi.start(guest.store, guest.instance)

        assertEquals(ChasmResult.Success(42), result)
    }
}
