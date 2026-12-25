package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.fixture.writeVector
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoryFileTest {

    @Test
    fun `reads and writes move one position`() {

        val session = sessionInCall()
        session.writeVector(0, 64, session.writeText(64, "ab"))
        val _ = session.loadVectors(0, 1)
        val tree = MemoryTree(created = 0)
        val node = FileNode(tree, inode = 2, created = 0, content = "0123".encodeToByteArray())
        val file = MemoryFile(tree, node, descriptorFlags = 0, clock = { 1 })

        val _ = file.write(session.memory, session.vectors)
        val _ = file.read(session.memory, session.vectors)
        val end = file.read(session.memory, session.vectors)

        assertEquals("ab23", node.bytes.toByteArray().decodeToString())
        assertEquals(Completion(0), end)
        assertEquals(Completion(4), file.tell())
    }

    @Test
    fun `an appending file writes at the end from any position`() {

        val session = sessionInCall()
        session.writeVector(0, 64, session.writeText(64, "ab"))
        val _ = session.loadVectors(0, 1)
        val tree = MemoryTree(created = 0)
        val node = FileNode(tree, inode = 2, created = 0, content = "0123".encodeToByteArray())
        val file = MemoryFile(tree, node, DescriptorFlags.APPEND, clock = { 1 })

        val _ = file.write(session.memory, session.vectors)

        assertEquals("0123ab", node.bytes.toByteArray().decodeToString())
        assertEquals(Completion(6), file.tell())
    }

    @Test
    fun `a write that would pass the largest size answers fbig`() {

        val session = sessionInCall()
        session.writeVector(0, 64, 1)
        val _ = session.loadVectors(0, 1)
        val tree = MemoryTree(created = 0)
        val file = MemoryFile(tree, FileNode(tree, inode = 2, created = 0), descriptorFlags = 0, clock = { 1 })

        assertEquals(Completion(Errno.FBIG), file.writeAt(session.memory, session.vectors, Long.MAX_VALUE))
        assertEquals(Completion(Errno.FBIG), file.writeAt(session.memory, session.vectors, Int.MAX_VALUE.toLong()))
        assertEquals(Errno.FBIG, file.resize(Int.MAX_VALUE + 1L))
    }

    @Test
    fun `an empty write past the end leaves the size alone`() {

        val session = sessionInCall()
        session.writeVector(0, 64, 0)
        val _ = session.loadVectors(0, 1)
        val tree = MemoryTree(created = 0)
        val node = FileNode(tree, inode = 2, created = 0)
        val file = MemoryFile(tree, node, descriptorFlags = 0, clock = { 1 })

        val written = file.writeAt(session.memory, session.vectors, 100)

        assertEquals(Completion(0), written)
        assertEquals(0, node.size)
    }

    @Test
    fun `a seek before the start is refused and keeps the position`() {

        val tree = MemoryTree(created = 0)
        val node = FileNode(tree, inode = 2, created = 0, content = "0123".encodeToByteArray())
        val file = MemoryFile(tree, node, descriptorFlags = 0, clock = { 1 })
        val _ = file.seek(-1, SeekOrigin.END)

        val refused = file.seek(-4, SeekOrigin.CURRENT)

        assertEquals(Completion(Errno.INVAL), refused)
        assertEquals(Completion(3), file.tell())
    }
}
