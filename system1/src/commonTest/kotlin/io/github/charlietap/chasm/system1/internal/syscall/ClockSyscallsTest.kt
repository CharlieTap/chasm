package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.internal.ClockId
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlin.test.Test
import kotlin.test.assertEquals

class ClockSyscallsTest {

    @Test
    fun `each clock answers with its own time`() {

        val session = sessionInCall()
        val syscalls = ClockSyscalls(session, realtime = { 5_000_000_000 }, monotonic = { 7 })

        val _ = syscalls.time(ClockId.REALTIME, 0)
        val _ = syscalls.time(ClockId.MONOTONIC, 8)
        val _ = syscalls.resolution(ClockId.MONOTONIC, 16)

        assertEquals(5_000_000_000, session.memory.readLong(0))
        assertEquals(7, session.memory.readLong(8))
        assertEquals(1, session.memory.readLong(16))
    }

    @Test
    fun `the processor clocks are invalid and a bad pointer faults`() {

        val session = sessionInCall()
        val syscalls = ClockSyscalls(session, realtime = { 1 }, monotonic = { 1 })

        assertEquals(Errno.INVAL, syscalls.time(2, 0))
        assertEquals(Errno.INVAL, syscalls.resolution(3, 0))
        assertEquals(Errno.FAULT, syscalls.time(ClockId.REALTIME, session.memory.size - 7))
    }
}
