package io.github.charlietap.chasm.system1

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class InMemoryFileSystemTest {

    @Test
    fun `a written file reads back and its folders exist`() {

        val files = InMemoryFileSystem()

        files.writeFile("data/reports/in.csv", byteArrayOf(1, 2, 3, 4, 5))

        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5), files.readFile("data/reports/in.csv"))
        assertEquals(listOf("data"), files.list(""))
        assertEquals(listOf("reports"), files.list("data"))
        assertEquals(listOf("in.csv"), files.list("data/reports"))
    }

    @Test
    fun `a second write replaces the file`() {

        val files = InMemoryFileSystem()

        files.writeFile("notes.txt", byteArrayOf(1, 2, 3))
        files.writeFile("notes.txt", byteArrayOf(4))

        assertContentEquals(byteArrayOf(4), files.readFile("notes.txt"))
        assertEquals(listOf("notes.txt"), files.list("/"))
    }

    @Test
    fun `the file keeps its own copy of the bytes`() {

        val files = InMemoryFileSystem()
        val written = byteArrayOf(1, 2)

        files.writeFile("notes.txt", written)
        written[0] = 9
        files.readFile("notes.txt")?.set(1, 9)

        assertContentEquals(byteArrayOf(1, 2), files.readFile("notes.txt"))
    }

    @Test
    fun `a leading slash or dot names the same path`() {

        val files = InMemoryFileSystem()

        files.writeFile("/data/a", byteArrayOf(1))
        files.writeFile("./data/b", byteArrayOf(2))

        assertEquals(listOf("a", "b"), files.list("data"))
        assertContentEquals(byteArrayOf(1), files.readFile("data/a"))
        assertContentEquals(byteArrayOf(2), files.readFile("/data/b"))
    }

    @Test
    fun `a missing file reads as null and a missing folder lists nothing`() {

        val files = InMemoryFileSystem()

        files.createDirectory("data")

        assertNull(files.readFile("data/none"))
        assertNull(files.readFile("data"))
        assertEquals(emptyList(), files.list("data"))
        assertEquals(emptyList(), files.list("none"))
    }

    @Test
    fun `a path that cannot hold a file is refused`() {

        val files = InMemoryFileSystem()
        files.writeFile("data", byteArrayOf(1))
        files.createDirectory("folder")

        for (path in listOf("data/a", "folder", "", "../a", "folder/..")) {
            assertFailsWith<IllegalArgumentException>(path) { files.writeFile(path, byteArrayOf(2)) }
        }
        for (path in listOf("data", "data/a", "folder/../b")) {
            assertFailsWith<IllegalArgumentException>(path) { files.createDirectory(path) }
        }
    }
}
