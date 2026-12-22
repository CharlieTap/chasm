package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.fixture.FakeDirectory
import io.github.charlietap.chasm.system1.fixture.FakeFile
import io.github.charlietap.chasm.system1.fixture.FakeLink
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.fakeDirectory
import io.github.charlietap.chasm.system1.fixture.fakeFile
import io.github.charlietap.chasm.system1.fixture.fakeLink
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.system1.fixture.pathSyscalls
import io.github.charlietap.chasm.system1.fixture.readText
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.LookupFlags
import io.github.charlietap.chasm.system1.internal.Rights
import io.github.charlietap.chasm.system1.internal.StatLayout
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.TimestampFlags
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class PathSyscallsTest {

    @Test
    fun `open creates a file and gives it the lowest free number`() {

        val base = fakeDirectory()
        val table = descriptorTable(descriptorEntry(fakeStream()), descriptorEntry(base))
        val session = sessionInCall(table)
        val length = session.writeText(0, "new")

        val errno = pathSyscalls(session, table).open(1, 0, 0, length, OpenFlags.CREATE, Rights.FD_WRITE, 0, 64)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(2, session.memory.readInt(64))
        assertEquals(listOf(false, true), listOf(table[2]?.canRead, table[2]?.canWrite))
        assertIs<FakeFile>(base.children["new"])
    }

    @Test
    fun `open refuses what cannot be opened`() {

        val base = fakeDirectory("file" to fakeFile(), "directory" to fakeDirectory(), "link" to fakeLink("file"))
        val table = descriptorTable(descriptorEntry(base), descriptorEntry(fakeStream()))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val file = session.writeText(0, "file")
        val slashed = session.writeText(16, "file/")
        val directory = session.writeText(32, "directory")
        val link = session.writeText(48, "link")
        val both = OpenFlags.CREATE or OpenFlags.DIRECTORY

        assertEquals(Errno.BADF, syscalls.open(9, 0, 0, file, 0, Rights.FD_READ, 0, 64))
        assertEquals(Errno.NOTDIR, syscalls.open(1, 0, 0, file, 0, Rights.FD_READ, 0, 64))
        assertEquals(Errno.FAULT, syscalls.open(0, 0, 0, file, 0, Rights.FD_READ, 0, 65533))
        assertEquals(Errno.FAULT, syscalls.open(0, 0, 65534, 8, 0, Rights.FD_READ, 0, 64))
        assertEquals(Errno.INVAL, syscalls.open(0, 0, 0, file, both, Rights.FD_READ, 0, 64))
        assertEquals(Errno.NOTDIR, syscalls.open(0, 0, 16, slashed, 0, Rights.FD_READ, 0, 64))
        assertEquals(Errno.ISDIR, syscalls.open(0, 0, 16, slashed, OpenFlags.CREATE, Rights.FD_WRITE, 0, 64))
        assertEquals(Errno.ISDIR, syscalls.open(0, 0, 32, directory, OpenFlags.DIRECTORY, Rights.FD_WRITE, 0, 64))
        assertEquals(Errno.LOOP, syscalls.open(0, 0, 48, link, 0, Rights.FD_READ, 0, 64))
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `open closes the file when the table is full`() {

        val base = fakeDirectory("file" to fakeFile())
        val table = DescriptorTable(limit = 1)
        val _ = table.insert(descriptorEntry(base))
        val session = sessionInCall(table)
        val length = session.writeText(0, "file")

        val errno = pathSyscalls(session, table).open(0, 0, 0, length, 0, Rights.FD_READ, 0, 64)

        assertEquals(Errno.MFILE, errno)
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `a path that is not text is refused`() {

        val table = descriptorTable(descriptorEntry(fakeDirectory()))
        val session = sessionInCall(table)
        session.memory.writeByte(0, 0xFF.toByte())

        assertEquals(Errno.ILSEQ, pathSyscalls(session, table).createDirectory(0, 0, 1))
    }

    @Test
    fun `a path longer than the limit is refused`() {

        val table = descriptorTable(descriptorEntry(fakeDirectory()))
        val session = sessionInCall(table, pages = 2u)

        assertEquals(Errno.NAMETOOLONG, pathSyscalls(session, table).createDirectory(0, 0, 65537))
    }

    @Test
    fun `a path that ends in a dot is neither removed nor renamed`() {

        val base = fakeDirectory("folder" to fakeDirectory())
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val dotted = session.writeText(0, "folder/./")
        val moved = session.writeText(16, "moved")

        assertEquals(Errno.INVAL, syscalls.removeDirectory(0, 0, dotted))
        assertEquals(Errno.INVAL, syscalls.rename(0, 0, dotted, 0, 16, moved))
        assertEquals(Errno.INVAL, syscalls.rename(0, 0, 6, 0, 0, dotted))
        assertEquals(setOf("folder"), base.children.keys)
    }

    @Test
    fun `a read only preopen refuses every change and still serves reads`() {

        val base = fakeDirectory("file" to fakeFile("content"), "directory" to fakeDirectory())
        val table = descriptorTable(descriptorEntry(base, readOnly = true))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val file = session.writeText(0, "file")
        val now = TimestampFlags.MODIFICATION_TIME_NOW

        val changes = listOf(
            syscalls.open(0, 0, 0, file, 0, Rights.FD_WRITE, 0, 64),
            syscalls.open(0, 0, 0, file, OpenFlags.TRUNCATE, 0, 0, 64),
            syscalls.open(0, 0, 0, file, OpenFlags.CREATE, 0, 0, 64),
            syscalls.createDirectory(0, 0, file),
            syscalls.removeDirectory(0, 0, file),
            syscalls.unlink(0, 0, file),
            syscalls.setTimes(0, 0, 0, file, 0, 0, now),
            syscalls.symlink(0, file, 0, 0, file),
            syscalls.rename(0, 0, file, 0, 0, file),
            syscalls.link(0, 0, 0, file, 0, 0, file),
        )

        assertEquals(changes.map { Errno.ROFS }, changes)
        assertEquals(Errno.SUCCESS, syscalls.stat(0, 0, 0, file, 128))
        assertEquals(Errno.SUCCESS, syscalls.open(0, 0, 0, file, 0, Rights.FD_READ, 0, 64))
        assertEquals(true, table[session.memory.readInt(64)]?.readOnly)
    }

    @Test
    fun `stat follows the last link only when asked`() {

        val base = fakeDirectory("link" to fakeLink("file"), "file" to fakeFile("content"))
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val length = session.writeText(0, "link")

        assertEquals(Errno.SUCCESS, syscalls.stat(0, LookupFlags.SYMLINK_FOLLOW, 0, length, 128))
        assertEquals(Filetype.REGULAR_FILE.code.toLong(), session.memory.readLong(128 + StatLayout.FILETYPE))
        assertEquals(7, session.memory.readLong(128 + StatLayout.FILE_SIZE))

        assertEquals(Errno.SUCCESS, syscalls.stat(0, 0, 0, length, 128))
        assertEquals(Filetype.SYMBOLIC_LINK.code.toLong(), session.memory.readLong(128 + StatLayout.FILETYPE))
    }

    @Test
    fun `set times refuses a time given twice`() {

        val file = fakeFile()
        val table = descriptorTable(descriptorEntry(fakeDirectory("file" to file)))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val length = session.writeText(0, "file")
        val twice = TimestampFlags.MODIFICATION_TIME or TimestampFlags.MODIFICATION_TIME_NOW

        assertEquals(Errno.INVAL, syscalls.setTimes(0, 0, 0, length, 1, 2, twice))
        assertEquals(0, file.modificationTime)
        assertEquals(Errno.SUCCESS, syscalls.setTimes(0, 0, 0, length, 1, 2, TimestampFlags.MODIFICATION_TIME))
        assertEquals(2, file.modificationTime)
    }

    @Test
    fun `read link writes as much of the target as fits`() {

        val base = fakeDirectory("link" to fakeLink("target"), "file" to fakeFile())
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val link = session.writeText(0, "link")
        val file = session.writeText(16, "file")

        assertEquals(Errno.SUCCESS, syscalls.readLink(0, 0, link, 100, 4, 64))
        assertEquals("targ", session.readText(100, session.memory.readInt(64)))
        assertEquals(Errno.INVAL, syscalls.readLink(0, 16, file, 100, 4, 64))
    }

    @Test
    fun `symlink keeps a relative target and refuses an absolute one`() {

        val base = fakeDirectory()
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val relative = session.writeText(0, "../far")
        val absolute = session.writeText(16, "/etc")
        val name = session.writeText(32, "link")

        assertEquals(Errno.PERM, syscalls.symlink(16, absolute, 0, 32, name))
        assertNull(base.children["link"])
        assertEquals(Errno.SUCCESS, syscalls.symlink(0, relative, 0, 32, name))
        assertEquals("../far", assertIs<FakeLink>(base.children["link"]).target)
    }

    @Test
    fun `rename moves between directories and asks for a directory when a slash does`() {

        val moved = fakeFile()
        val target = fakeDirectory()
        val base = fakeDirectory("file" to moved, "target" to target, "folder" to fakeDirectory())
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val slashed = session.writeText(0, "file/")
        val inside = session.writeText(16, "target/moved")
        val folder = session.writeText(32, "folder")
        val renamed = session.writeText(48, "renamed/")

        assertEquals(Errno.NOTDIR, syscalls.rename(0, 0, slashed, 0, 16, inside))
        assertEquals(Errno.SUCCESS, syscalls.rename(0, 0, slashed - 1, 0, 16, inside))
        assertEquals(moved, target.children["moved"])
        assertEquals(Errno.SUCCESS, syscalls.rename(0, 32, folder, 0, 48, renamed))
        assertIs<FakeDirectory>(base.children["renamed"])
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `link and unlink act on the name`() {

        val file = fakeFile("content")
        val base = fakeDirectory("file" to file, "folder" to fakeDirectory())
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val name = session.writeText(0, "file/")
        val second = session.writeText(16, "second")
        val folder = session.writeText(32, "folder/")

        assertEquals(Errno.SUCCESS, syscalls.link(0, 0, 0, name - 1, 0, 16, second))
        assertEquals(Errno.NOTDIR, syscalls.unlink(0, 0, name))
        assertEquals(Errno.ISDIR, syscalls.unlink(0, 32, folder))
        assertEquals(Errno.SUCCESS, syscalls.unlink(0, 0, name - 1))
        assertContentEquals(listOf("folder", "second"), base.children.keys.toList())
        assertEquals(file, base.children["second"])
    }

    @Test
    fun `directories are created and removed with or without a slash`() {

        val base = fakeDirectory("file" to fakeFile())
        val table = descriptorTable(descriptorEntry(base))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val folder = session.writeText(0, "folder/")
        val file = session.writeText(16, "file")

        assertEquals(Errno.SUCCESS, syscalls.createDirectory(0, 0, folder))
        assertEquals(Errno.EXIST, syscalls.createDirectory(0, 16, file))
        assertEquals(Errno.NOTDIR, syscalls.removeDirectory(0, 16, file))
        assertEquals(Errno.SUCCESS, syscalls.removeDirectory(0, 0, folder - 1))
        assertEquals(setOf("file"), base.children.keys)
    }
}
