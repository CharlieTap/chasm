package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.host.HostFunctionException
import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.event
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.system1.fixture.pollSyscalls
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.subscribe
import io.github.charlietap.chasm.system1.fixture.subscribeToClock
import io.github.charlietap.chasm.system1.internal.ClockFlags
import io.github.charlietap.chasm.system1.internal.EventFlags
import io.github.charlietap.chasm.system1.internal.EventType
import io.github.charlietap.chasm.system1.internal.SubscriptionLayout
import io.github.charlietap.chasm.system1.internal.Termination
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeReader
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class PollSyscallsTest {

    @Test
    fun `no subscriptions is invalid`() {

        val table = descriptorTable()
        val session = sessionInCall(table)

        val errno = pollSyscalls(session, table).poll(0, 1024, 0, 2048)

        assertEquals(Errno.INVAL, errno)
    }

    @Test
    fun `an unknown clock and an unknown event are invalid`() {

        val table = descriptorTable()
        val session = sessionInCall(table)
        val syscalls = pollSyscalls(session, table)

        session.subscribeToClock(0, id = 2, timeout = 0)
        val clock = syscalls.poll(0, 1024, 1, 2048)
        session.subscribe(0, type = 3, fd = 0)
        val event = syscalls.poll(0, 1024, 1, 2048)

        assertEquals(listOf(Errno.INVAL, Errno.INVAL), listOf(clock, event))
    }

    @Test
    fun `subscriptions beyond the memory fault`() {

        val table = descriptorTable()
        val session = sessionInCall(table)
        val syscalls = pollSyscalls(session, table)

        assertEquals(Errno.FAULT, syscalls.poll(0, 1024, -1, 2048))
        assertEquals(Errno.FAULT, syscalls.poll(session.memory.size - 47, 1024, 1, 2048))
        assertEquals(Errno.FAULT, syscalls.poll(0, session.memory.size - 31, 1, 2048))
        assertEquals(Errno.FAULT, syscalls.poll(0, 1024, 1, session.memory.size - 3))
    }

    @Test
    fun `an elapsed clock is reported with its user data`() {

        val table = descriptorTable()
        val session = sessionInCall(table)
        session.subscribeToClock(0, timeout = 5, flags = ClockFlags.ABSOLUTE_TIME)

        val errno = pollSyscalls(session, table, monotonic = { 9 }).poll(0, 1024, 1, 2048)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(1, session.memory.readInt(2048))
        assertEquals(event(userData = 0, type = EventType.CLOCK), session.event(1024))
    }

    @Test
    fun `a clock that never advances is read once and still fires`() {

        val table = descriptorTable()
        val session = sessionInCall(table)
        var reads = 0
        val frozen = WasiClock {
            reads++
            1_000
        }
        session.subscribeToClock(0, timeout = 20_001_000, flags = ClockFlags.ABSOLUTE_TIME)

        val syscalls = pollSyscalls(session, table, monotonic = frozen)
        val elapsed = measureTime {
            val _ = syscalls.poll(0, 1024, 1, 2048)
        }

        assertEquals(1, session.memory.readInt(2048))
        assertEquals(1, reads)
        assertTrue(elapsed >= 20.milliseconds)
    }

    @Test
    fun `a pipe that becomes readable wakes the poll`() = runTest {

        val pipe = WasiPipe()
        val table = descriptorTable(descriptorEntry(PipeReader(pipe)))
        val session = sessionInCall(table)
        session.subscribe(0, EventType.READ, fd = 0)

        withContext(Dispatchers.Default) {
            launch {
                delay(20)
                val _ = pipe.write(byteArrayOf(1, 2, 3))
            }
            val _ = pollSyscalls(session, table).poll(0, 1024, 1, 2048)
        }

        assertEquals(event(userData = 0, type = EventType.READ, byteCount = 3), session.event(1024))
    }

    @Test
    fun `two ready pipes are both reported and a waiting one is not`() = runTest {

        val first = WasiPipe()
        val second = WasiPipe()
        val _ = first.write(byteArrayOf(1))
        val _ = second.write(byteArrayOf(1, 2))
        val table = descriptorTable(
            descriptorEntry(PipeReader(first)),
            descriptorEntry(PipeReader(WasiPipe())),
            descriptorEntry(PipeReader(second)),
        )
        val session = sessionInCall(table)
        repeat(3) { index -> session.subscribe(index * SubscriptionLayout.SIZE, EventType.READ, fd = index) }

        val _ = pollSyscalls(session, table).poll(0, 1024, 3, 2048)

        assertEquals(2, session.memory.readInt(2048))
        assertEquals(event(userData = 0, type = EventType.READ, byteCount = 1), session.event(1024))
        assertEquals(event(userData = 96, type = EventType.READ, byteCount = 2), session.event(1056))
    }

    @Test
    fun `a stale signal does not end the poll early`() = runTest {

        val pipe = WasiPipe()
        val table = descriptorTable(descriptorEntry(PipeReader(pipe)))
        val session = sessionInCall(table)
        val _ = pipe.write(byteArrayOf(1))
        val _ = pipe.takeBytes(1) { _, _, _, _ -> }
        session.subscribe(0, EventType.READ, fd = 0)
        session.subscribeToClock(48, timeout = 20_000_000)

        val _ = pollSyscalls(session, table).poll(0, 1024, 2, 2048)

        assertEquals(1, session.memory.readInt(2048))
        assertEquals(event(userData = 48, type = EventType.CLOCK), session.event(1024))
    }

    @Test
    fun `a pipe whose host end closed is ready and hung up`() {

        val table = descriptorTable(
            descriptorEntry(PipeReader(WasiPipe().apply { close() })),
            descriptorEntry(PipeWriter(WasiPipe(capacity = 8).apply { close() })),
        )
        val session = sessionInCall(table)
        session.subscribe(0, EventType.READ, fd = 0)
        session.subscribe(48, EventType.WRITE, fd = 1)

        val _ = pollSyscalls(session, table).poll(0, 1024, 2, 2048)

        assertEquals(event(userData = 0, type = EventType.READ, flags = EventFlags.HANGUP), session.event(1024))
        assertEquals(event(userData = 48, type = EventType.WRITE, flags = EventFlags.HANGUP), session.event(1056))
    }

    @Test
    fun `an unknown descriptor and one that cannot be polled are events`() {

        val table = descriptorTable(descriptorEntry(fakeStream()))
        val session = sessionInCall(table)
        session.subscribe(0, EventType.WRITE, fd = 0)
        session.subscribe(48, EventType.READ, fd = 9)

        val _ = pollSyscalls(session, table).poll(0, 1024, 2, 2048)

        assertEquals(2, session.memory.readInt(2048))
        assertEquals(event(userData = 0, errno = Errno.NOTSUP, type = EventType.WRITE), session.event(1024))
        assertEquals(event(userData = 48, errno = Errno.BADF, type = EventType.READ), session.event(1056))
    }

    @Test
    fun `a cancel during the wait stops the guest`() = runTest {

        val table = descriptorTable(descriptorEntry(PipeReader(WasiPipe())))
        val session = sessionInCall(table)
        val job = Job()
        session.job = job
        session.subscribe(0, EventType.READ, fd = 0)

        withContext(Dispatchers.Default) {
            launch {
                delay(20)
                job.cancel()
            }
            assertFailsWith<HostFunctionException> { pollSyscalls(session, table).poll(0, 1024, 1, 2048) }
        }

        assertEquals(Termination.Cancelled, session.termination)
    }

    @Test
    fun `an absolute deadline above the signed range is compared as unsigned`() {

        val table = descriptorTable()
        val session = sessionInCall(table)
        val syscalls = pollSyscalls(session, table, monotonic = { Long.MIN_VALUE })
        session.subscribeToClock(0, timeout = Long.MIN_VALUE, flags = ClockFlags.ABSOLUTE_TIME)

        assertEquals(Errno.SUCCESS, syscalls.poll(0, 1024, 1, 2048))
        assertEquals(event(userData = 0), session.event(1024))
    }

    @Test
    fun `a wait on a pipe ends when its Wasi closes`() {

        val pipe = WasiPipe()
        val reader = PipeReader(pipe)
        pipe.attachGuestReader(this)
        val table = descriptorTable(descriptorEntry(reader))
        val session = sessionInCall(table)
        session.subscribe(0, EventType.READ, 0)

        reader.close()

        assertEquals(Errno.SUCCESS, pollSyscalls(session, table).poll(0, 1024, 1, 2048))
        assertEquals(Errno.BADF, reader.read(session.memory, session.vectors).errno)
    }
}
