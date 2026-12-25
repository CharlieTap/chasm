package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.fixture.opened
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.Stat
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoryDirectoryTest {

    @Test
    fun `entries deleted while listing hide none of the others`() {

        val files = InMemoryFileSystem()
        for (name in listOf("a", "b", "c", "d")) {
            files.writeFile(name, ByteArray(0))
        }
        val directory = files.open(PreopenDirectory("/"), clock = { 1 }).opened()

        val listed = ArrayList<String>()
        var cookie = 0L
        repeat(6) {
            val _ = directory.readEntries(cookie) { next, _, _, name ->
                cookie = next
                listed += name
                false
            }
            val _ = directory.unlink(listed.last())
        }

        assertEquals(listOf(".", "..", "a", "b", "c", "d"), listed)
        assertEquals(emptyList(), files.list("/"))
    }

    @Test
    fun `a rename replaces a file and lists it once`() {

        val files = InMemoryFileSystem()
        files.writeFile("draft", byteArrayOf(1))
        files.writeFile("final", byteArrayOf(2))
        val directory = files.open(PreopenDirectory("/"), clock = { 1 }).opened()

        val renamed = directory.rename("draft", directory, "final")

        assertEquals(Errno.SUCCESS, renamed)
        assertEquals(listOf("final"), files.list("/"))
        assertEquals(listOf<Byte>(1), files.readFile("final")?.toList())
    }

    @Test
    fun `a rename moves a folder with its files and counts the links`() {

        val files = InMemoryFileSystem()
        files.writeFile("from/folder/file", byteArrayOf(1))
        files.createDirectory("to")
        val from = files.open(PreopenDirectory("from"), clock = { 1 }).opened()
        val to = files.open(PreopenDirectory("to"), clock = { 1 }).opened()
        val fromStat = Stat()
        val toStat = Stat()

        val renamed = from.rename("folder", to, "moved")
        val _ = from.stat(fromStat)
        val _ = to.stat(toStat)

        assertEquals(Errno.SUCCESS, renamed)
        assertEquals(listOf("file"), files.list("to/moved"))
        assertEquals(2, fromStat.linkCount)
        assertEquals(3, toStat.linkCount)
    }

    @Test
    fun `a rename of a folder with files onto itself succeeds`() {

        val files = InMemoryFileSystem()
        files.writeFile("folder/file", byteArrayOf(1))
        val directory = files.open(PreopenDirectory("/"), clock = { 1 }).opened()

        val renamed = directory.rename("folder", directory, "folder")

        assertEquals(Errno.SUCCESS, renamed)
        assertEquals(listOf("file"), files.list("folder"))
    }

    @Test
    fun `a rename that cannot be done changes nothing`() {

        val files = InMemoryFileSystem()
        files.writeFile("full/file", byteArrayOf(1))
        files.createDirectory("outer/inner")
        files.writeFile("file", byteArrayOf(2))
        val root = files.open(PreopenDirectory("/"), clock = { 1 }).opened()
        val inner = files.open(PreopenDirectory("outer/inner"), clock = { 1 }).opened()
        val other = InMemoryFileSystem().open(PreopenDirectory("/"), clock = { 1 }).opened()

        assertEquals(Errno.INVAL, root.rename("outer", inner, "outer"))
        assertEquals(Errno.NOTEMPTY, root.rename("outer", root, "full"))
        assertEquals(Errno.NOTDIR, root.rename("outer", root, "file"))
        assertEquals(Errno.ISDIR, root.rename("file", root, "full"))
        assertEquals(Errno.XDEV, root.rename("file", other, "file"))
        assertEquals(Errno.NOENT, root.rename("missing", root, "file"))
        assertEquals(listOf("full", "outer", "file"), files.list("/"))
    }

    @Test
    fun `both names of a linked file reach the same bytes`() {

        val files = InMemoryFileSystem()
        files.writeFile("first", byteArrayOf(1))
        val directory = files.open(PreopenDirectory("/"), clock = { 1 }).opened()
        val stat = Stat()

        val linked = directory.link("first", directory, "second")
        val _ = directory.stat("first", stat)
        val _ = directory.unlink("first")

        assertEquals(Errno.SUCCESS, linked)
        assertEquals(2, stat.linkCount)
        assertEquals(listOf<Byte>(1), files.readFile("second")?.toList())
    }

    @Test
    fun `a removed folder takes no new entries`() {

        val files = InMemoryFileSystem()
        files.createDirectory("folder")
        val root = files.open(PreopenDirectory("/"), clock = { 1 }).opened()
        val folder = files.open(PreopenDirectory("folder"), clock = { 1 }).opened()

        val _ = root.removeDirectory("folder")

        assertEquals(Errno.NOENT, folder.createDirectory("child"))
        assertEquals(Errno.NOENT, folder.open("file", OpenFlags.CREATE, 0, canRead = true, canWrite = true))
        assertEquals(emptyList(), files.list("/"))
    }

    @Test
    fun `each preopen stamps files with its own clock`() {

        val files = InMemoryFileSystem()
        val first = files.open(PreopenDirectory("/"), clock = { 5 }).opened()
        val second = files.open(PreopenDirectory("/"), clock = { 9 }).opened()
        val firstStat = Stat()
        val secondStat = Stat()

        val _ = first.createDirectory("a")
        val _ = second.createDirectory("b")
        val _ = first.stat("a", firstStat)
        val _ = first.stat("b", secondStat)

        assertEquals(5, firstStat.modificationTime)
        assertEquals(9, secondStat.modificationTime)
    }

    @Test
    fun `replacing one name of a linked file leaves the other with one link`() {

        val files = InMemoryFileSystem()
        files.writeFile("first", byteArrayOf(1))
        val directory = files.open(PreopenDirectory("/"), clock = { 1 }).opened()
        val stat = Stat()

        val _ = directory.link("first", directory, "second")
        files.writeFile("first", byteArrayOf(2))
        val _ = directory.stat("second", stat)

        assertEquals(1, stat.linkCount)
        assertEquals(listOf<Byte>(1), files.readFile("second")?.toList())
    }
}
