package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.memoriesModule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails

class MemoryTest {

    @Test
    fun numbers_are_written_and_read() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        memory.writeByte(1, -1)
        memory.writeShort(3, -2)
        memory.writeInt(5, -3)
        memory.writeLong(9, Long.MIN_VALUE + 5)
        memory.writeFloat(17, 1.5f)
        memory.writeDouble(21, -2.25)

        assertEquals(-1, memory.readByte(1))
        assertEquals(-2, memory.readShort(3))
        assertEquals(-3, memory.readInt(5))
        assertEquals(Long.MIN_VALUE + 5, memory.readLong(9))
        assertEquals(1.5f, memory.readFloat(17))
        assertEquals(-2.25, memory.readDouble(21))
        assertEquals(UByte.MAX_VALUE, memory.readUByte(1))
        assertEquals((UShort.MAX_VALUE - 1u).toUShort(), memory.readUShort(3))
        assertEquals(UInt.MAX_VALUE - 2u, memory.readUInt(5))
        assertEquals((Long.MIN_VALUE + 5).toULong(), memory.readULong(9))
        assertEquals(listOf<Byte>(-3, -1, -1, -1), List(4) { index -> memory.readByte(5 + index) })
    }

    @Test
    fun bytes_are_copied_from_and_to_offsets() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        for (length in listOf(0, 1, 7, 8, 9, 10_000)) {

            val source = ByteArray(length + 3) { index -> (index * 7 + 1).toByte() }
            val destination = ByteArray(length + 3)
            memory.writeBytes(101, source, 1, length)
            memory.readBytes(destination, 101, length, 2)

            assertContentEquals(source.copyOfRange(1, 1 + length), destination.copyOfRange(2, 2 + length), "$length bytes")
            assertEquals(listOf<Byte>(0, 0, 0), listOf(destination[0], destination[1], destination[length + 2]), "around $length bytes")
        }
    }

    @Test
    fun the_defaults_cover_the_whole_buffer() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        memory.writeBytes(10, byteArrayOf(1, 2, 3))
        memory.writeBytes(20, byteArrayOf(4, 5, 6), 1)
        val first = ByteArray(3)
        val second = ByteArray(3)
        memory.readBytes(first, 10, 3)
        memory.readBytes(second, 20, 3)

        assertEquals(listOf<Byte>(1, 2, 3), first.toList())
        assertEquals(listOf<Byte>(5, 6, 0), second.toList())
    }

    @Test
    fun strings_are_utf_8() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        val text = "\uFEFFhéllo 👋"
        val length = text.encodeToByteArray().size
        memory.fill(0, 0x55, 64)
        memory.writeUtf8String(8, text)
        val afterText = memory.readByte(8 + length)
        memory.writeByte(8 + length, 0)

        assertEquals(text, memory.readUtf8String(8, length))
        assertEquals(text, memory.readNullTerminatedUtf8String(8))
        assertEquals("", memory.readUtf8String(8, 0))
        assertEquals("", memory.readNullTerminatedUtf8String(8 + length))
        assertEquals(0x55, afterText)
    }

    @Test
    fun fill_copy_and_move_work_inside_one_memory() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        memory.writeUtf8String(0, "abcdef")
        memory.fill(100, -7, 3)
        memory.copy(0, 50, 6)
        memory.move(0, 2, 6)

        assertEquals(listOf<Byte>(0, -7, -7, -7, 0), List(5) { index -> memory.readByte(99 + index) })
        assertEquals("abcdef", memory.readUtf8String(50, 6))
        assertEquals("ababcdef", memory.readUtf8String(0, 8))
    }

    @Test
    fun copy_and_move_work_between_two_memories() = runTest {

        val instance = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val memory = instance.memory("memory")
        val pixels = instance.memory("pixels")
        memory.writeUtf8String(0, "abcdef")
        pixels.copy(1, 10, 4, memory)
        memory.move(10, 20, 4, pixels)

        assertEquals("bcde", pixels.readUtf8String(10, 4))
        assertEquals("bcde", memory.readUtf8String(20, 4))
    }

    @Test
    fun a_memory_grows_up_to_its_limit() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        memory.writeInt(0, 5)
        val before = memory.pages to memory.byteSize
        val previous = memory.grow(2)
        memory.writeInt(3 * 65_536 - 4, 7)

        assertEquals(1 to 65_536, before)
        assertEquals(1, previous)
        assertEquals(3 to 3 * 65_536, memory.pages to memory.byteSize)
        assertEquals(5, memory.readInt(0))
        assertEquals(7, memory.readInt(3 * 65_536 - 4))
        assertEquals(-1, memory.grow(1))
        assertEquals(3, memory.pages)
    }

    @Test
    fun an_access_past_the_end_fails() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }
        val end = 65_536
        memory.fill(0, 1, end)
        val accesses = listOf(
            { memory.readByte(end) },
            { memory.readShort(end - 1) },
            { memory.readInt(end - 3) },
            { memory.readLong(end - 7) },
            { memory.readFloat(end - 3) },
            { memory.readDouble(end - 7) },
            { memory.readUtf8String(end - 3, 4) },
            { memory.readNullTerminatedUtf8String(end - 3) },
            { memory.readBytes(ByteArray(8), end - 3, 4) },
            { memory.writeByte(end, 1) },
            { memory.writeShort(end - 1, 1) },
            { memory.writeInt(end - 3, 1) },
            { memory.writeLong(end - 7, 1L) },
            { memory.writeFloat(end - 3, 1f) },
            { memory.writeDouble(end - 7, 1.0) },
            { memory.writeBytes(end - 3, ByteArray(4)) },
            { memory.writeUtf8String(end - 3, "four") },
            { memory.fill(end - 3, 1, 4) },
            { memory.copy(0, end - 3, 4) },
            { memory.move(end - 3, 0, 4) },
            { memory.readInt(-4) },
        )

        accesses.forEachIndexed { index, access ->
            assertFails("access $index") { access() }
        }
    }

    @Test
    fun a_buffer_that_is_too_small_fails() = runTest {

        val memory = instantiate(memoriesModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created.memory("memory") }

        assertFails { memory.readBytes(ByteArray(3), 0, 4) }
        assertFails { memory.readBytes(ByteArray(4), 0, 4, 1) }
        assertFails { memory.writeBytes(0, ByteArray(3), 0, 4) }
        assertFails { memory.writeBytes(0, ByteArray(3), -1, 2) }
    }
}
