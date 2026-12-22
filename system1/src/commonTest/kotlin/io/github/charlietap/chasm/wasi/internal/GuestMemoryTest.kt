package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.memory.growMemory
import io.github.charlietap.chasm.embedding.memory.readByte
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.readLong
import io.github.charlietap.chasm.embedding.memory.readShort
import io.github.charlietap.chasm.embedding.memory.writeBytes
import io.github.charlietap.chasm.embedding.memory.writeInt
import io.github.charlietap.chasm.embedding.memory.writeLong
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuestMemoryTest {

    @Test
    fun `attach again after growth sees the new size and keeps the contents`() {

        val memory = memory(store(), memoryType(limits = limits(1u, 4u)))
        val guest = GuestMemory()

        guest.attach(memory)
        guest.writeLong(65528, 0x0102030405060708)
        assertEquals(1, growMemory(memory, 1))
        guest.attach(memory)

        assertEquals(131072, guest.size)
        assertEquals(0x0102030405060708, guest.readLong(65528))
        assertEquals(0x0102030405060708, readLong(memory, 65528))
    }

    @Test
    fun `attach moves to another memory of the same size`() {

        val store = store()
        val first = memory(store, memoryType(limits = limits(1u)))
        val second = memory(store, memoryType(limits = limits(1u)))
        val guest = GuestMemory()

        guest.attach(first)
        guest.writeInt(0, 117)
        guest.attach(second)
        guest.writeInt(0, 118)

        assertEquals(117, readInt(first, 0))
        assertEquals(118, readInt(second, 0))
    }

    @Test
    fun `reads see what the engine wrote at unaligned addresses`() {

        val memory = memory(store(), memoryType(limits = limits(1u)))
        val guest = GuestMemory()
        val bytes = ByteArray(6)

        guest.attach(memory)
        writeInt(memory, 1, 0x80706050.toInt())
        writeLong(memory, 65527, -0x0102030405060708)
        writeBytes(memory, 101, byteArrayOf(1, 2, 3, 4))
        guest.read(101, bytes, 1, 4)

        assertEquals(0x80706050.toInt(), guest.readInt(1))
        assertEquals(-0x0102030405060708, guest.readLong(65527))
        assertContentEquals(byteArrayOf(0, 1, 2, 3, 4, 0), bytes)
    }

    @Test
    fun `writes are visible to the engine at unaligned addresses`() {

        val memory = memory(store(), memoryType(limits = limits(1u)))
        val guest = GuestMemory()

        guest.attach(memory)
        guest.writeByte(65535, -2)
        guest.writeShort(1, -3)
        guest.writeInt(5, -4)
        guest.writeLong(11, -5)
        guest.write(101, byteArrayOf(0, 1, 2, 3, 4, 0), 1, 4)

        assertEquals(-2, readByte(memory, 65535))
        assertEquals(-3, readShort(memory, 1))
        assertEquals(-4, readInt(memory, 5))
        assertEquals(-5, readLong(memory, 11))
        assertContentEquals(byteArrayOf(0, 1, 2, 3, 4, 0), readBytes(memory, ByteArray(6), 100, 6))
    }

    @Test
    fun `an empty transfer at the end of memory moves nothing`() {

        val memory = memory(store(), memoryType(limits = limits(1u)))
        val guest = GuestMemory()

        guest.attach(memory)
        guest.read(65536, ByteArray(0), 0, 0)
        guest.write(65536, ByteArray(0), 0, 0)

        assertEquals(65536, guest.size)
    }

    @Test
    fun `holds compares unsigned ranges with the size`() {

        val guest = GuestMemory()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))

        assertTrue(guest.holds(65535, 1))
        assertTrue(guest.holds(65536, 0))
        assertTrue(guest.holds(0, 65536))
        assertFalse(guest.holds(65535, 2))
        assertFalse(guest.holds(65537, 0))
        assertFalse(guest.holds(-1, 1))
        assertFalse(guest.holds(0, -1))
        assertFalse(guest.holds(-1, -1))
    }
}
