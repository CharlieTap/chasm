package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import kotlin.test.Test
import kotlin.test.assertEquals

class IoVectorsTest {

    @Test
    fun `load reads every pointer and length`() {

        val guest = GuestMemory()
        val vectors = IoVectors()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))
        guest.writeInt(64, 1024)
        guest.writeInt(68, 10)
        guest.writeInt(72, 65536)
        guest.writeInt(76, 0)

        assertEquals(Errno.SUCCESS, vectors.load(guest, 64, 2))
        assertEquals(2, vectors.count)
        assertEquals(10, vectors.byteCount)
        assertEquals(listOf(1024, 65536), List(2, vectors::pointer))
        assertEquals(listOf(10, 0), List(2, vectors::length))
    }

    @Test
    fun `load holds more vectors than it starts with room for`() {

        val guest = GuestMemory()
        val vectors = IoVectors()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))
        for (index in 0 until 1024) {
            guest.writeInt(index * 8, index)
            guest.writeInt(index * 8 + 4, 1)
        }

        assertEquals(Errno.SUCCESS, vectors.load(guest, 0, 1024))
        assertEquals(1024, vectors.byteCount)
        assertEquals(1023, vectors.pointer(1023))
    }

    @Test
    fun `load of no vectors is empty`() {

        val guest = GuestMemory()
        val vectors = IoVectors()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))

        assertEquals(Errno.SUCCESS, vectors.load(guest, 65536, 0))
        assertEquals(0, vectors.count)
        assertEquals(0, vectors.byteCount)
    }

    @Test
    fun `load refuses vectors that reach past the end of memory`() {

        val guest = GuestMemory()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))

        assertEquals(Errno.FAULT, IoVectors().load(guest, 65529, 1))
        assertEquals(Errno.FAULT, IoVectors().load(guest, -8, 1))
        assertEquals(Errno.FAULT, IoVectors().load(guest, 0, -1))
    }

    @Test
    fun `load refuses a buffer that reaches past the end of memory`() {

        val guest = GuestMemory()
        guest.attach(memory(store(), memoryType(limits = limits(1u))))
        guest.writeInt(0, 65535)
        guest.writeInt(4, 2)
        guest.writeInt(8, 0)
        guest.writeInt(12, -1)

        assertEquals(Errno.FAULT, IoVectors().load(guest, 0, 1))
        assertEquals(Errno.FAULT, IoVectors().load(guest, 8, 1))
    }
}
