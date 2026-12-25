package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.copyTree
import io.github.charlietap.chasm.system1.fixture.createNamedPipe
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.directoryOpeners
import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.openedDirectory
import io.github.charlietap.chasm.system1.fixture.pathSyscalls
import io.github.charlietap.chasm.system1.fixture.reopened
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.internal.LookupFlags
import io.github.charlietap.chasm.system1.internal.Rights
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ConfinementTest {

    @Test
    fun `no path reaches a file outside the base`() = directoryTest { base, path ->

        Path(checkNotNull(path.parent), "secret").writeBytes(byteArrayOf(1))
        val _ = base.createDirectory("directory")
        val _ = base.symlink("../secret", "leaf")
        val _ = base.symlink("..", "middle")
        val _ = base.symlink("middle", "chain")
        val absolute = base.symlink(Path(checkNotNull(path.parent), "secret").toString(), "absolute")
        val table = descriptorTable(descriptorEntry(base.reopened()))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val follow = LookupFlags.SYMLINK_FOLLOW
        val paths = buildList {
            addAll(listOf("../secret", "directory/../../secret", "/secret", "leaf", "middle/secret", "chain/secret"))
            if (absolute == Errno.SUCCESS) {
                add("absolute")
            }
        }

        for (escaping in paths) {

            val length = session.writeText(0, escaping)
            val outcomes = listOf(
                syscalls.open(0, follow, 0, length, 0, Rights.FD_READ, 0, 1024),
                syscalls.open(0, follow, 0, length, OpenFlags.CREATE, Rights.FD_WRITE, 0, 1024),
                syscalls.open(0, follow, 0, length, OpenFlags.TRUNCATE, Rights.FD_WRITE, 0, 1024),
                syscalls.stat(0, follow, 0, length, 1024),
                syscalls.setTimes(0, follow, 0, length, 0, 0, TimestampFlags.MODIFICATION_TIME),
                syscalls.link(0, follow, 0, length, 0, 0, length),
            )

            assertEquals(outcomes.map { Errno.PERM }, outcomes, escaping)
        }
    }

    @Test
    fun `names outside the base are neither removed nor created`() = directoryTest { base, path ->

        val outside = checkNotNull(path.parent)
        Path(outside, "secret").writeBytes(byteArrayOf(1))
        val _ = base.symlink("..", "middle")
        val table = descriptorTable(descriptorEntry(base.reopened()))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val secret = session.writeText(0, "middle/secret")
        val created = session.writeText(64, "middle/created")

        val outcomes = listOf(
            syscalls.unlink(0, 0, secret),
            syscalls.removeDirectory(0, 0, secret),
            syscalls.rename(0, 0, secret, 0, 64, created),
            syscalls.createDirectory(0, 64, created),
            syscalls.symlink(0, secret, 0, 64, created),
        )

        assertEquals(outcomes.map { Errno.PERM }, outcomes)
        assertTrue(SystemFileSystem.exists(Path(outside, "secret")))
        assertFalse(SystemFileSystem.exists(Path(outside, "created")))
    }

    @Test
    fun `an open directory does not follow a link that took its place`() = directoryTest { base, path ->

        Path(checkNotNull(path.parent), "secret").writeBytes(byteArrayOf(1))
        val _ = base.createDirectory("directory")
        val table = descriptorTable(descriptorEntry(base.reopened()))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val directory = session.writeText(0, "directory")
        val moved = session.writeText(32, "moved")
        val outside = session.writeText(64, "..")
        val secret = session.writeText(96, "secret")
        assertEquals(Errno.SUCCESS, syscalls.open(0, 0, 0, directory, OpenFlags.DIRECTORY, Rights.FD_READDIR, 0, 1024))

        assertEquals(Errno.SUCCESS, syscalls.rename(0, 0, directory, 0, 32, moved))
        assertEquals(Errno.SUCCESS, syscalls.symlink(64, outside, 0, 0, directory))

        assertEquals(Errno.NOENT, syscalls.open(1, 0, 96, secret, 0, Rights.FD_READ, 0, 1024))
        assertEquals(Errno.NOENT, syscalls.stat(1, 0, 96, secret, 1024))
        assertEquals(Errno.NOENT, syscalls.unlink(1, 96, secret))
    }

    @Test
    fun `links inside the base are followed and a loop ends`() = directoryTest { base, path ->

        val _ = base.createDirectory("directory")
        Path(path, "directory", "file").writeBytes(byteArrayOf(1, 2, 3))
        val _ = base.symlink("directory", "first")
        val _ = base.symlink("first/file", "second")
        val _ = base.symlink("loop", "loop")
        val table = descriptorTable(descriptorEntry(base.reopened()))
        val session = sessionInCall(table)
        val syscalls = pathSyscalls(session, table)
        val second = session.writeText(0, "second")
        val loop = session.writeText(32, "loop")

        assertEquals(Errno.SUCCESS, syscalls.stat(0, LookupFlags.SYMLINK_FOLLOW, 0, second, 1024))
        assertEquals(Errno.LOOP, syscalls.stat(0, LookupFlags.SYMLINK_FOLLOW, 32, loop, 1024))
    }

    @Test
    fun `a hard link to a link never links the file it points at`() = directoryTest { base, path ->

        Path(checkNotNull(path.parent), "secret").writeBytes(byteArrayOf(1))
        val _ = base.symlink("../secret", "link")

        assertEquals(Errno.SUCCESS, base.link("link", base, "second"))

        val stat = Stat()
        assertEquals(Errno.SUCCESS, base.stat("second", stat))
        assertEquals(Filetype.SYMBOLIC_LINK, stat.type)
        assertEquals(Value("../secret"), base.readLink("second"))
    }

    @Test
    fun `a directory whose name went to another one never reaches through the new one`() = directoryTest { base, path ->

        val outside = checkNotNull(path.parent)
        Path(outside, "secret").writeBytes(ByteArray(7))
        val _ = base.createDirectory("directory")
        Path(path, "directory", "file").writeBytes(byteArrayOf(1))
        val directory = assertIs<Value<Directory>>(base.openDirectory("directory")).value

        assertEquals(Errno.SUCCESS, base.rename("directory", base, "moved"))
        assertEquals(Errno.SUCCESS, base.createDirectory("directory"))
        Path(path, "directory").let { replacement ->
            val replaced = openedDirectory(replacement)
            assertEquals(Errno.SUCCESS, replaced.symlink("../../secret", "file"))
            val _ = replaced.close()
        }

        val _ = directory.link("file", base, "linked")
        val _ = directory.close()

        val stat = Stat()
        if (base.stat("linked", stat) == Errno.SUCCESS) {
            assertNotEquals(7, stat.size)
        }
    }

    @Test
    fun `a preopen inside another cannot be turned into a link out of both`() = directoryTest { base, path ->

        Path(checkNotNull(path.parent), "secret").writeBytes(byteArrayOf(1))

        directoryOpeners.forEachIndexed { index, open ->

            val name = "inner$index"
            val _ = base.createDirectory(name)
            val inner = open(Path(path, name))

            assertEquals(Errno.SUCCESS, base.rename(name, base, "moved$index"))
            assertEquals(Errno.SUCCESS, base.symlink("..", name))

            assertEquals(Errno.NOENT, inner.stat("secret", Stat()))
            assertEquals(Errno.NOENT, inner.readLink("secret"))
            val _ = inner.createDirectory("created")
            val _ = inner.close()
        }

        assertFalse(SystemFileSystem.exists(Path(checkNotNull(path.parent), "created")))
    }

    @Test
    fun `a named pipe in the middle of a path is refused without waiting`() = directoryTest { base, path ->
        if (createNamedPipe(Path(path, "pipe"))) {
            assertEquals(Errno.NOTDIR, base.openDirectory("pipe"))
        }
    }
}
