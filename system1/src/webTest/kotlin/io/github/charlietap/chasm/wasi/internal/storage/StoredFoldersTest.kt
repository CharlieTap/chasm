package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.system1.fixture.opened
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.FileNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryDirectory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

class StoredFoldersTest {

    @Test
    fun `links and times are read back and removed files are gone`() = runTest {

        val stored = assertNotNull(storedFolders.acquire("tree", now = 5))
        stored.tree.putFile("folder/file", byteArrayOf(1, 2, 3), now = 1_700_000_000_123_456_789)
        stored.tree.putFile("removed", byteArrayOf(4), now = 6)
        val root = MemoryDirectory(stored.tree, stored.tree.root, clock = { 7 })
        val folder = root.openDirectory("folder").opened()
        val linked = folder.link("file", root, "linked")
        val symlinked = root.symlink("folder/file", "symlink")
        val removed = root.unlink("removed")
        stored.release()

        val reopened = assertNotNull(storedFolders.acquire("tree", now = 8))
        val file = assertIs<FileNode>(reopened.tree.find("folder/file"))
        val reopenedRoot = MemoryDirectory(reopened.tree, reopened.tree.root, clock = { 9 })
        val names = ArrayList<String>()
        reopened.tree.root.forEachChild { name, _ -> names += name }
        val stat = Stat()
        val statted = reopenedRoot.stat("folder", stat)
        reopened.release()

        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS, Errno.SUCCESS, Errno.SUCCESS), listOf(linked, symlinked, removed, statted))
        assertEquals(listOf("folder", "linked", "symlink"), names)
        assertEquals("folder/file", reopenedRoot.readLink("symlink").opened())
        assertEquals(file, reopened.tree.find("linked"))
        assertEquals(2, file.linkCount)
        assertEquals(1_700_000_000_123_456_789, file.modificationTime)
        assertEquals(7, file.changeTime)
        assertEquals(listOf<Byte>(1, 2, 3), file.bytes.toByteArray().toList())
        assertEquals(2, stat.linkCount)
    }

    @Test
    fun `a file changed twice keeps its last content and one untouched keeps its own`() = runTest {

        val stored = assertNotNull(storedFolders.acquire("changed", now = 1))
        stored.tree.putFile("changed", byteArrayOf(1), now = 2)
        stored.tree.putFile("untouched", byteArrayOf(9), now = 2)
        val first = stored.awaitSaved()
        stored.tree.putFile("changed", byteArrayOf(2, 2), now = 3)
        val second = stored.awaitSaved()
        stored.tree.putFile("changed", byteArrayOf(3), now = 4)
        stored.release()

        val reopened = assertNotNull(storedFolders.acquire("changed", now = 5))
        val changed = assertIs<FileNode>(reopened.tree.find("changed")).bytes.toByteArray()
        val untouched = assertIs<FileNode>(reopened.tree.find("untouched")).bytes.toByteArray()
        reopened.release()

        assertEquals(listOf(null, null), listOf(first, second))
        assertEquals(listOf<Byte>(3), changed.toList())
        assertEquals(listOf<Byte>(9), untouched.toList())
    }

    @Test
    fun `a new inode never repeats a stored one`() = runTest {

        val stored = assertNotNull(storedFolders.acquire("inodes", now = 1))
        stored.tree.putFile("folder/file", byteArrayOf(1), now = 2)
        stored.release()
        val saved = stored.awaitSaved()

        val reopened = assertNotNull(storedFolders.acquire("inodes", now = 3))
        reopened.tree.putFile("new", byteArrayOf(2), now = 4)
        val inodes = listOf("", "folder", "folder/file", "new").map { path -> assertNotNull(reopened.tree.find(path)).inode }
        reopened.release()

        assertEquals(null, saved)
        assertEquals(4, inodes.toSet().size)
        assertIs<DirectoryNode>(reopened.tree.find("folder"))
        assertNotSame(stored, reopened)
    }
}
