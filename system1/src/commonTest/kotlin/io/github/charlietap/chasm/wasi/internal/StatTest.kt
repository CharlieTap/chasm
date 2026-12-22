package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StatTest {

    @Test
    fun `stat tells files directories and links apart`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(5))
        val _ = base.createDirectory("directory")
        val _ = base.symlink("file", "link")
        val stat = Stat()

        val types = listOf("file", "directory", "link", ".").map { name ->
            assertEquals(Errno.SUCCESS, base.stat(name, stat))
            stat.type
        }

        val expected = listOf(Filetype.REGULAR_FILE, Filetype.DIRECTORY, Filetype.SYMBOLIC_LINK, Filetype.DIRECTORY)
        assertEquals(expected, types)
        assertEquals(Errno.NOENT, base.stat("missing", stat))
    }

    @Test
    fun `an open file and its name describe the same file`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(5))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value
        val opened = Stat()
        val named = Stat()

        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(file.stat(opened), base.stat("file", named)))
        val _ = file.close()

        assertEquals(listOf(named.device, named.inode, 5L, 1L), listOf(opened.device, opened.inode, opened.size, opened.linkCount))
        assertEquals(named.modificationTime, opened.modificationTime)
    }

    @Test
    fun `an open file is still described after its name went to another file`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(5))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value
        val before = Stat()
        val after = Stat()
        val replacement = Stat()
        assertEquals(Errno.SUCCESS, file.stat(before))

        Path(path, "other").writeBytes(ByteArray(9))
        assertEquals(Errno.SUCCESS, base.rename("other", base, "file"))

        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(file.stat(after), base.stat("file", replacement)))
        val _ = file.close()
        assertEquals(listOf(before.inode, 5L, 0L), listOf(after.inode, after.size, after.linkCount))
        assertNotEquals(replacement.inode, after.inode)
    }

    @Test
    fun `each time is set kept or taken from the clock`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(1))
        val both = TimestampFlags.ACCESS_TIME or TimestampFlags.MODIFICATION_TIME
        val stat = Stat()

        assertEquals(Errno.SUCCESS, base.setTimes("file", 1_000_000_000, 2_000_000_000, both))
        assertEquals(Errno.SUCCESS, base.stat("file", stat))
        assertEquals(listOf(1_000_000_000L, 2_000_000_000L), listOf(stat.accessTime, stat.modificationTime))

        assertEquals(Errno.SUCCESS, base.setTimes("file", 3_000_000_000, 9, TimestampFlags.ACCESS_TIME))
        assertEquals(Errno.SUCCESS, base.stat("file", stat))
        assertEquals(listOf(3_000_000_000L, 2_000_000_000L), listOf(stat.accessTime, stat.modificationTime))

        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value
        assertEquals(Errno.SUCCESS, file.setTimes(9, 9, TimestampFlags.MODIFICATION_TIME_NOW))
        assertEquals(Errno.SUCCESS, file.stat(stat))
        val _ = file.close()
        assertEquals(3_000_000_000, stat.accessTime)
        assertTrue(stat.modificationTime > 1_700_000_000_000_000_000)
    }

    @Test
    fun `setting the times of a link leaves its target alone`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(1))
        val _ = base.symlink("file", "link")
        val target = Stat()
        val link = Stat()

        assertEquals(Errno.SUCCESS, base.setTimes("link", 0, 5_000_000_000, TimestampFlags.MODIFICATION_TIME))
        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(base.stat("link", link), base.stat("file", target)))

        assertEquals(5_000_000_000, link.modificationTime)
        assertTrue(target.modificationTime > 1_700_000_000_000_000_000)
    }
}
