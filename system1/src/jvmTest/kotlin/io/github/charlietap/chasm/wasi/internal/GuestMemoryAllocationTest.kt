package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.system1.fixture.allocatedBytes
import kotlin.test.Test
import kotlin.test.assertEquals

class GuestMemoryAllocationTest {

    @Test
    fun `attaching again and reading allocates nothing`() {

        val memory = memory(store(), memoryType(limits = limits(1u)))
        val guest = GuestMemory()
        guest.attach(memory)
        guest.writeInt(16, 1)

        var total = 0
        val allocated = List(2) {
            allocatedBytes(10_000) {
                guest.attach(memory)
                total += guest.readInt(16)
            }
        }

        assertEquals(20_000, total)
        assertEquals(0, allocated.last())
    }
}
