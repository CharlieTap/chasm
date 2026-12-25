package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.entryNames
import io.github.charlietap.chasm.system1.fixture.readBytes
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectorySink
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DirectoryTest {

    @Test
    fun `directories are created once and removed when empty`() = directoryTest { base, path ->

        assertEquals(Errno.SUCCESS, base.createDirectory("directory"))
        assertEquals(Errno.EXIST, base.createDirectory("directory"))
        Path(path, "directory", "file").writeBytes(byteArrayOf(1))
        assertEquals(Errno.NOTEMPTY, base.removeDirectory("directory"))

        val child = assertIs<Value<Directory>>(base.openDirectory("directory")).value
        assertEquals(Errno.NOTDIR, child.removeDirectory("file"))
        assertEquals(Errno.SUCCESS, child.unlink("file"))
        val _ = child.close()

        assertEquals(Errno.ISDIR, base.unlink("directory"))
        assertEquals(Errno.SUCCESS, base.removeDirectory("directory"))
        assertEquals(Errno.NOENT, base.removeDirectory("directory"))
        assertEquals(Errno.NOENT, base.unlink("directory"))
    }

    @Test
    fun `a name leads to the directory it has now`() = directoryTest { base, path ->

        val _ = base.createDirectory("directory")
        val first = assertIs<Value<Directory>>(base.openDirectory("directory")).value
        val _ = base.rename("directory", base, "moved")
        val _ = base.createDirectory("directory")
        Path(path, "directory", "new").writeBytes(byteArrayOf(1))
        Path(path, "moved", "old").writeBytes(byteArrayOf(1))

        val second = assertIs<Value<Directory>>(base.openDirectory("directory")).value
        val moved = assertIs<Value<Directory>>(base.openDirectory("moved")).value

        assertEquals(setOf("new"), second.entryNames().keys)
        assertEquals(setOf("old"), moved.entryNames().keys)

        val _ = first.close()
        val _ = moved.close()
        assertEquals(setOf("new"), second.entryNames().keys)
        val _ = second.close()
    }

    @Test
    fun `rename moves and replaces across directories`() = directoryTest { base, path ->

        val _ = base.createDirectory("target")
        Path(path, "file").writeBytes(byteArrayOf(1))
        Path(path, "target", "file").writeBytes(byteArrayOf(2, 2))
        val target = assertIs<Value<Directory>>(base.openDirectory("target")).value

        assertEquals(Errno.SUCCESS, base.rename("file", target, "file"))
        assertEquals(Errno.NOENT, base.rename("file", target, "file"))
        val _ = target.close()

        assertContentEquals(byteArrayOf(1), Path(path, "target", "file").readBytes())
        assertEquals(mapOf("target" to Filetype.DIRECTORY), base.entryNames())
    }

    @Test
    fun `rename refuses to mix files and directories`() = directoryTest { base, path ->

        val _ = base.createDirectory("empty")
        val _ = base.createDirectory("full")
        Path(path, "full", "file").writeBytes(byteArrayOf(1))
        Path(path, "file").writeBytes(byteArrayOf(1))

        assertEquals(Errno.ISDIR, base.rename("file", base, "empty"))
        assertEquals(Errno.NOTDIR, base.rename("empty", base, "file"))
        assertEquals(Errno.NOTEMPTY, base.rename("empty", base, "full"))
        assertEquals(Errno.SUCCESS, base.rename("full", base, "empty"))

        val empty = assertIs<Value<Directory>>(base.openDirectory("empty")).value
        assertEquals(Errno.INVAL, base.rename("empty", empty, "inside"))
        val _ = empty.close()
    }

    @Test
    fun `a hard link shares the file`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(byteArrayOf(1, 2))
        val _ = base.createDirectory("directory")

        assertEquals(Errno.SUCCESS, base.link("file", base, "second"))
        assertEquals(Errno.EXIST, base.link("file", base, "second"))
        assertEquals(Errno.PERM, base.link("directory", base, "third"))
        assertEquals(Errno.NOENT, base.link("missing", base, "third"))

        val first = Stat()
        val second = Stat()
        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(base.stat("file", first), base.stat("second", second)))
        assertEquals(first.inode, second.inode)
        assertEquals(listOf(2L, 2L), listOf(first.linkCount, second.linkCount))
    }

    @Test
    fun `a link gives back its target`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(byteArrayOf(1))

        assertEquals(Errno.SUCCESS, base.symlink("missing/target", "link"))
        assertEquals(Errno.EXIST, base.symlink("other", "link"))
        assertEquals(Errno.SUCCESS, base.createDirectory("directory"))
        assertEquals(Errno.EXIST, base.symlink("other", "directory"))
        assertEquals(Value("missing/target"), base.readLink("link"))
        assertEquals(Errno.INVAL, base.readLink("file"))
        assertEquals(Errno.NOENT, base.readLink("missing"))
    }

    @Test
    fun `a listing continues from its cookie after entries were removed`() = directoryTest { base, path ->

        val names = (0 until 20).map { index -> "file$index" }
        names.forEach { name -> Path(path, name).writeBytes(byteArrayOf(1)) }
        val seen = ArrayList<String>()
        val sink = DirectorySink { _, _, _, name ->
            seen += name
            false
        }

        var cookie = 0L
        var before = -1
        while (seen.size != before) {
            before = seen.size
            assertEquals(Errno.SUCCESS, base.readEntries(cookie, sink))
            if (seen.size != before && seen.last() in names) {
                assertEquals(Errno.SUCCESS, base.unlink(seen.last()))
            }
            cookie++
        }

        assertEquals((names + listOf(".", "..")).sorted(), seen.sorted())
        assertEquals(emptyMap(), base.entryNames())
    }
}
