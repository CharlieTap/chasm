@file:OptIn(ExperimentalForeignApi::class, UnsafeHostApi::class)

package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.memory.growMemory
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.unsafeBorrowMemoryPointer
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.host.UnsafeHostApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.set
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class BorrowedMemoryPointerTest {

    @Test
    fun `a write through the pointer reaches the memory before and after it grows`() {

        val memory = memory(store(), memoryType(limits = limits(1u, 2u)))
        val pointer = assertNotNull(unsafeBorrowMemoryPointer(memory))

        pointer[65535] = 117
        assertContentEquals(byteArrayOf(117), readBytes(memory, ByteArray(1), 65535, 1))

        assertEquals(1, growMemory(memory, 1))
        val grown = assertNotNull(unsafeBorrowMemoryPointer(memory))

        grown[131071] = 118
        assertContentEquals(byteArrayOf(117), readBytes(memory, ByteArray(1), 65535, 1))
        assertContentEquals(byteArrayOf(118), readBytes(memory, ByteArray(1), 131071, 1))
    }
}
