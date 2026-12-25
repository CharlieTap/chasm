package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.fakeFile
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.internal.Rights
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.descriptor.ClosedInput
import io.github.charlietap.chasm.wasi.internal.descriptor.DiscardOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeReader
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeWriter
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class DescriptorSyscallsTest {

    @Test
    fun `a write to a full pipe moves what fits and reports that count`() {

        val pipe = WasiPipe(capacity = 3)
        val table = descriptorTable(descriptorEntry(PipeWriter(pipe)))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        session.memory.writeInt(0, 16)
        session.memory.writeInt(4, 5)
        session.memory.write(16, byteArrayOf(1, 2, 3, 4, 5), 0, 5)

        val errno = syscalls.write(0, 0, 1, 8)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(3, session.memory.readInt(8))
        assertEquals(3L, pipe.pendingBytes)
    }

    @Test
    fun `a read scatters over its vectors`() = runTest {

        val pipe = WasiPipe()
        val _ = pipe.write(byteArrayOf(1, 2, 3))
        val table = descriptorTable(descriptorEntry(PipeReader(pipe)))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        session.memory.writeInt(0, 64)
        session.memory.writeInt(4, 2)
        session.memory.writeInt(8, 128)
        session.memory.writeInt(12, 2)

        val errno = syscalls.read(0, 0, 2, 32)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(3, session.memory.readInt(32))
        assertEquals(0x0201, session.memory.readInt(64))
        assertEquals(0x03, session.memory.readInt(128))
    }

    @Test
    fun `a pipe with the nonblocking flag answers again`() {

        val table = descriptorTable(descriptorEntry(PipeReader(WasiPipe())))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        session.memory.writeInt(0, 64)
        session.memory.writeInt(4, 2)

        val flagged = syscalls.setFlags(0, DescriptorFlags.NONBLOCKING)
        val errno = syscalls.read(0, 0, 1, 32)

        assertEquals(Errno.SUCCESS, flagged)
        assertEquals(Errno.AGAIN, errno)
    }

    @Test
    fun `a write to a pipe the host closed answers pipe`() {

        val pipe = WasiPipe().apply { close() }
        val table = descriptorTable(descriptorEntry(PipeWriter(pipe)))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        val errno = syscalls.write(0, 0, 0, 8)

        assertEquals(Errno.PIPE, errno)
    }

    @Test
    fun `a transfer checks its descriptor and its pointers`() {

        val table = descriptorTable(
            descriptorEntry(canWrite = false),
            descriptorEntry(),
        )
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        session.memory.writeInt(0, session.memory.size - 1)
        session.memory.writeInt(4, 2)

        assertEquals(Errno.BADF, syscalls.write(0, 0, 0, 8))
        assertEquals(Errno.BADF, syscalls.read(1, 0, 0, 8))
        assertEquals(Errno.BADF, syscalls.write(7, 0, 0, 8))
        assertEquals(Errno.INVAL, syscalls.write(1, 0, 1025, 8))
        assertEquals(Errno.INVAL, syscalls.write(1, 0, -1, 8))
        assertEquals(Errno.FAULT, syscalls.write(1, 0, 1, session.memory.size - 3))
        assertEquals(Errno.FAULT, syscalls.write(1, session.memory.size - 7, 1, 8))
        assertEquals(Errno.FAULT, syscalls.write(1, 0, 1, 8))
    }

    @Test
    fun `stat reports the type and the flags and the rights`() {

        val table = descriptorTable(descriptorEntry(ClosedInput(), canWrite = false, flags = DescriptorFlags.APPEND))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        val errno = syscalls.descriptorStat(0, 64)
        val rights = session.memory.readLong(72)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(Filetype.CHARACTER_DEVICE.code.toInt() or (DescriptorFlags.APPEND shl 16), session.memory.readInt(64))
        assertEquals(Rights.FD_READ, rights and (Rights.FD_READ or Rights.FD_WRITE or Rights.FD_SEEK or Rights.FD_TELL))
        assertEquals(0L, session.memory.readLong(80))
    }

    @Test
    fun `flags outside the five known ones are invalid`() {

        val table = descriptorTable(descriptorEntry())
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        assertEquals(Errno.INVAL, syscalls.setFlags(0, 1 shl 5))
        assertEquals(Errno.BADF, syscalls.setFlags(1, 0))
        assertEquals(Errno.NOTSUP, syscalls.setRights(0))
        assertEquals(Errno.BADF, syscalls.setRights(1))
    }

    @Test
    fun `a preopen reports its guest path`() {

        val table = descriptorTable(
            descriptorEntry(guestPath = "/data".encodeToByteArray()),
            descriptorEntry(),
        )
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        val name = ByteArray(5)

        val stat = syscalls.preopenStat(0, 32)
        val named = syscalls.preopenName(0, 64, 5)
        session.memory.read(64, name, 0, 5)

        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(stat, named))
        assertEquals(0, session.memory.readInt(32))
        assertEquals(5, session.memory.readInt(36))
        assertContentEquals("/data".encodeToByteArray(), name)
        assertEquals(Errno.NAMETOOLONG, syscalls.preopenName(0, 64, 4))
        assertEquals(Errno.BADF, syscalls.preopenStat(1, 32))
    }

    @Test
    fun `close frees the number`() {

        val stream = fakeStream()
        val table = descriptorTable(descriptorEntry(stream))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        val first = syscalls.close(0)
        val second = syscalls.close(0)

        assertEquals(listOf(Errno.SUCCESS, Errno.BADF), listOf(first, second))
        assertEquals(1, stream.closeCount)
    }

    @Test
    fun `a stream that cannot be nonblocking refuses the flag`() {

        val table = descriptorTable(descriptorEntry(fakeStream()))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        assertEquals(Errno.NOTSUP, syscalls.setFlags(0, DescriptorFlags.NONBLOCKING))
        assertEquals(Errno.SUCCESS, syscalls.setFlags(0, 0))
        assertEquals(0, table[0]?.flags)
    }

    @Test
    fun `a transfer whose total does not fit its result is invalid`() {

        val table = descriptorTable(descriptorEntry(DiscardOutput()))
        val session = sessionInCall(table, pages = 65uL)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))
        repeat(1024) { index -> session.memory.writeInt(index * 8 + 4, 1 shl 22) }

        val whole = syscalls.write(0, 0, 1024, 8192)
        val fitting = syscalls.write(0, 0, 1023, 8192)

        assertEquals(listOf(Errno.INVAL, Errno.SUCCESS), listOf(whole, fitting))
        assertEquals(1023u * (1u shl 22), session.memory.readInt(8192).toUInt())
    }

    @Test
    fun `a file keeps the sync flags it was opened with`() {

        val table = descriptorTable(descriptorEntry(fakeFile(), flags = DescriptorFlags.SYNC))
        val session = sessionInCall(table)
        val syscalls = DescriptorSyscalls(session, table, Waiter(session))

        assertEquals(Errno.SUCCESS, syscalls.setFlags(0, DescriptorFlags.SYNC or DescriptorFlags.APPEND))
        assertEquals(Errno.NOTSUP, syscalls.setFlags(0, DescriptorFlags.APPEND))
        assertEquals(DescriptorFlags.SYNC or DescriptorFlags.APPEND, table[0]?.flags)
    }
}
