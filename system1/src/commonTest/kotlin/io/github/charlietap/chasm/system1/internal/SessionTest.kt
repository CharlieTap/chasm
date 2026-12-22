package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.host.HostFunctionException
import io.github.charlietap.chasm.system1.fixture.session
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SessionTest {

    @Test
    fun `a call inside a call throws and the next call works`() {

        val session = session()
        session.beginCall(null)

        assertFailsWith<HostFunctionException> { session.beginCall(null) }

        session.endCall()
        session.beginCall(null)
    }

    @Test
    fun `no call begins after the guest stopped`() {

        val session = session()

        assertFailsWith<HostFunctionException> { session.terminate(Termination.Exit(3)) }
        assertFailsWith<HostFunctionException> { session.beginCall(null) }

        assertEquals(Termination.Exit(3), session.termination)
    }

    @Test
    fun `a cancelled job stops the guest at its next call`() {

        val session = session()
        session.job = Job().apply { cancel() }

        assertFailsWith<HostFunctionException> { session.beginCall(null) }

        assertEquals(Termination.Cancelled, session.termination)
    }

    @Test
    fun `a cancel after an exit keeps the exit code`() {

        val session = session()

        assertFailsWith<HostFunctionException> { session.terminate(Termination.Exit(0)) }
        session.markCancelled()

        assertEquals(Termination.Exit(0), session.termination)
    }

    @Test
    fun `a call without a memory sees an empty one`() {

        val session = session()

        session.beginCall(null)

        assertEquals(0, session.memory.size)
    }
}
