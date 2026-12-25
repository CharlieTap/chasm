package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.fixture.readText
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.fixture.writeVector
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MemoryBytesTest {

    @Test
    fun `a read fills each vector in turn and skips an empty one`() {

        val session = sessionInCall()
        session.writeVector(0, 64, 0)
        session.writeVector(1, 70, 2)
        session.writeVector(2, 80, 8)
        val _ = session.loadVectors(0, 3)

        val count = MemoryBytes("chasm".encodeToByteArray()).readInto(session.memory, session.vectors, 1)

        assertEquals(4, count)
        assertEquals("ha", session.readText(70, 2))
        assertEquals("sm\u0000", session.readText(80, 3))
    }

    @Test
    fun `a read at the end returns nothing`() {

        val session = sessionInCall()
        session.writeVector(0, 64, 4)
        val _ = session.loadVectors(0, 1)

        val count = MemoryBytes(byteArrayOf(7)).readInto(session.memory, session.vectors, 1)

        assertEquals(0, count)
    }

    @Test
    fun `a write gathers each vector and grows the file`() {

        val session = sessionInCall()
        session.writeVector(0, 64, session.writeText(64, "as"))
        session.writeVector(1, 0, 0)
        session.writeVector(2, 81, session.writeText(81, "m!"))
        val _ = session.loadVectors(0, 3)
        val bytes = MemoryBytes("ch".encodeToByteArray())

        val count = bytes.writeFrom(session.memory, session.vectors, 2)

        assertEquals(4, count)
        assertEquals("chasm!", bytes.toByteArray().decodeToString())
    }

    @Test
    fun `a write past the end leaves zeros in the gap`() {

        val session = sessionInCall()
        session.writeVector(0, 64, session.writeText(64, "z"))
        val _ = session.loadVectors(0, 1)
        val bytes = MemoryBytes("a".encodeToByteArray())

        val _ = bytes.writeFrom(session.memory, session.vectors, 3)

        assertContentEquals(byteArrayOf(97, 0, 0, 122), bytes.toByteArray())
    }

    @Test
    fun `bytes cut off by a resize come back as zeros`() {

        val bytes = MemoryBytes(byteArrayOf(1, 2, 3, 4))

        bytes.resize(1)
        bytes.resize(3)
        bytes.resize(200)

        assertEquals(200, bytes.size)
        assertContentEquals(byteArrayOf(1, 0, 0, 0), bytes.toByteArray().copyOf(4))
    }
}
