package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.fakeDirectory
import io.github.charlietap.chasm.system1.fixture.fakeFile
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.system1.fixture.fileSyscalls
import io.github.charlietap.chasm.system1.fixture.readText
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.fixture.writeVector
import io.github.charlietap.chasm.system1.internal.DirectoryEntryLayout
import io.github.charlietap.chasm.system1.internal.StatLayout
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.TimestampFlags
import kotlin.test.Test
import kotlin.test.assertEquals

class FileSyscallsTest {

    @Test
    fun `positional transfers leave the position alone`() {

        val file = fakeFile("0123456789")
        val table = descriptorTable(descriptorEntry(file))
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)
        session.writeVector(0, 100, 2)
        session.writeVector(1, 200, 3)

        assertEquals(Errno.SUCCESS, syscalls.readAt(0, 0, 2, 4, 64))
        assertEquals(5, session.memory.readInt(64))
        assertEquals("45678", session.readText(100, 2) + session.readText(200, 3))
        assertEquals(Errno.SUCCESS, syscalls.writeAt(0, 0, 2, 0, 64))
        assertEquals("4567856789", file.content.decodeToString())
        assertEquals(Errno.SUCCESS, syscalls.tell(0, 64))
        assertEquals(0, session.memory.readLong(64))
    }

    @Test
    fun `positional transfers refuse what cannot seek`() {

        val table = descriptorTable(
            descriptorEntry(fakeFile(), canRead = false, canWrite = false),
            descriptorEntry(fakeStream()),
            descriptorEntry(fakeDirectory()),
            descriptorEntry(fakeFile()),
        )
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)

        val outcomes = listOf(
            syscalls.readAt(9, 0, 0, 0, 64),
            syscalls.readAt(0, 0, 0, 0, 64),
            syscalls.writeAt(0, 0, 0, 0, 64),
            syscalls.readAt(1, 0, 0, 0, 64),
            syscalls.readAt(2, 0, 0, 0, 64),
            syscalls.readAt(3, 0, 0, -1, 64),
            syscalls.readAt(3, 0, 0, 0, 65533),
        )

        val expected = listOf(Errno.BADF, Errno.BADF, Errno.BADF, Errno.SPIPE, Errno.BADF, Errno.INVAL, Errno.FAULT)
        assertEquals(expected, outcomes)
    }

    @Test
    fun `seek and tell move and report the position`() {

        val table = descriptorTable(
            descriptorEntry(fakeFile("0123456789")),
            descriptorEntry(fakeStream()),
            descriptorEntry(fakeDirectory()),
        )
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)

        assertEquals(Errno.SUCCESS, syscalls.seek(0, -3, SeekOrigin.END, 64))
        assertEquals(7, session.memory.readLong(64))
        assertEquals(Errno.SUCCESS, syscalls.tell(0, 72))
        assertEquals(7, session.memory.readLong(72))
        assertEquals(Errno.INVAL, syscalls.seek(0, 0, 3, 64))
        assertEquals(Errno.SPIPE, syscalls.seek(1, 0, SeekOrigin.START, 64))
        assertEquals(Errno.BADF, syscalls.seek(2, 0, SeekOrigin.START, 64))
        assertEquals(Errno.FAULT, syscalls.tell(0, 65529))
    }

    @Test
    fun `sync works on files and directories only`() {

        val table = descriptorTable(
            descriptorEntry(fakeFile()),
            descriptorEntry(fakeDirectory()),
            descriptorEntry(fakeStream()),
        )
        val syscalls = fileSyscalls(sessionInCall(table), table)

        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS, Errno.INVAL, Errno.BADF), (0..3).map(syscalls::sync))
        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS, Errno.INVAL, Errno.BADF), (0..3).map(syscalls::syncData))
    }

    @Test
    fun `advise checks its arguments and allocate is not supported`() {

        val table = descriptorTable(descriptorEntry(fakeFile()), descriptorEntry(fakeDirectory()), descriptorEntry(fakeStream()))
        val syscalls = fileSyscalls(sessionInCall(table), table)

        assertEquals(Errno.SUCCESS, syscalls.advise(0, 0, 0, 5))
        assertEquals(Errno.INVAL, syscalls.advise(0, 0, 0, 6))
        assertEquals(Errno.INVAL, syscalls.advise(0, -1, 0, 0))
        assertEquals(Errno.BADF, syscalls.advise(1, 0, 0, 0))
        assertEquals(listOf(Errno.NOTSUP, Errno.BADF, Errno.NOTSUP, Errno.BADF), (0..3).map(syscalls::allocate))
    }

    @Test
    fun `stat describes files directories and streams`() {

        val table = descriptorTable(
            descriptorEntry(fakeFile("content")),
            descriptorEntry(fakeDirectory()),
            descriptorEntry(fakeStream()),
        )
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)

        val described = (0..2).map { fd ->
            assertEquals(Errno.SUCCESS, syscalls.fileStat(fd, 128))
            session.memory.readLong(128 + StatLayout.FILETYPE) to session.memory.readLong(128 + StatLayout.FILE_SIZE)
        }

        val types = listOf(Filetype.REGULAR_FILE, Filetype.DIRECTORY, Filetype.CHARACTER_DEVICE)
        assertEquals(types.map { type -> type.code.toLong() }.zip(listOf(7L, 0L, 0L)), described)
        assertEquals(Errno.FAULT, syscalls.fileStat(0, 65500))
    }

    @Test
    fun `resize needs a file open for writing and a size that is not negative`() {

        val file = fakeFile("content")
        val table = descriptorTable(descriptorEntry(file), descriptorEntry(fakeFile(), canWrite = false))
        val syscalls = fileSyscalls(sessionInCall(table), table)

        assertEquals(Errno.INVAL, syscalls.resize(0, -1))
        assertEquals(Errno.INVAL, syscalls.resize(1, 0))
        assertEquals(Errno.SUCCESS, syscalls.resize(0, 3))
        assertEquals("con", file.content.decodeToString())
    }

    @Test
    fun `set times refuses a read only entry and a time given twice`() {

        val table = descriptorTable(descriptorEntry(fakeFile()), descriptorEntry(fakeFile(), readOnly = true))
        val syscalls = fileSyscalls(sessionInCall(table), table)
        val twice = TimestampFlags.ACCESS_TIME or TimestampFlags.ACCESS_TIME_NOW

        assertEquals(Errno.INVAL, syscalls.setTimes(0, 1, 2, twice))
        assertEquals(Errno.ROFS, syscalls.setTimes(1, 1, 2, TimestampFlags.ACCESS_TIME))
        assertEquals(Errno.SUCCESS, syscalls.setTimes(0, 1, 2, TimestampFlags.ACCESS_TIME))
    }

    @Test
    fun `read directory cuts the last record at the end of the buffer`() {

        val table = descriptorTable(descriptorEntry(fakeDirectory("file" to fakeFile())))
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)

        assertEquals(Errno.SUCCESS, syscalls.readDirectory(0, 0, 40, 0, 1024))
        assertEquals(40, session.memory.readInt(1024))
        assertEquals(1, session.memory.readLong(DirectoryEntryLayout.NEXT_COOKIE))
        assertEquals(".", session.readText(DirectoryEntryLayout.SIZE, 1))
        assertEquals(2, session.memory.readLong(DirectoryEntryLayout.SIZE + 1 + DirectoryEntryLayout.NEXT_COOKIE))
    }

    @Test
    fun `read directory continues from a cookie and ends short of the buffer`() {

        val table = descriptorTable(descriptorEntry(fakeDirectory("file" to fakeFile())), descriptorEntry(fakeFile()))
        val session = sessionInCall(table)
        val syscalls = fileSyscalls(session, table)

        assertEquals(Errno.SUCCESS, syscalls.readDirectory(0, 0, 512, 2, 1024))
        assertEquals(DirectoryEntryLayout.SIZE + 4, session.memory.readInt(1024))
        assertEquals(4, session.memory.readInt(DirectoryEntryLayout.NAME_LENGTH))
        assertEquals(30, session.memory.readLong(DirectoryEntryLayout.INODE))
        assertEquals("file", session.readText(DirectoryEntryLayout.SIZE, 4))
        assertEquals(Errno.SUCCESS, syscalls.readDirectory(0, 0, 512, 3, 1024))
        assertEquals(0, session.memory.readInt(1024))
        assertEquals(Errno.NOTDIR, syscalls.readDirectory(1, 0, 512, 0, 1024))
        assertEquals(Errno.FAULT, syscalls.readDirectory(0, 65000, 5000, 0, 1024))
    }
}
