package io.github.charlietap.chasm.embedding

import io.github.charlietap.chasm.embedding.fixture.MEMORY_IMPORT_MODULE
import io.github.charlietap.chasm.embedding.fixture.instantiate
import io.github.charlietap.chasm.embedding.fixture.interpreterStore
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.runtime.memory.LinearMemory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeMappedMemoryOwnershipTest {

    @Test
    fun `dropInstance leaves imported mapped memory alive in its store`() = runTest {

        val runtime = store()
        val store = interpreterStore(runtime)
        val memory = memory(store, memoryType(limits = limits(min = 1u, max = 1u)))
        val backing = runtime.memories.single().data
        val importingInstance = instantiate(store, MEMORY_IMPORT_MODULE, listOf(Import("env", "memory", memory)))

        dropInstance(importingInstance)

        assertEquals(LinearMemory.PAGE_SIZE, backing.byteSize)
        backing.writeI32(7, 0x12345678)
        assertEquals(0x12345678, backing.readI32(7))
    }
}
