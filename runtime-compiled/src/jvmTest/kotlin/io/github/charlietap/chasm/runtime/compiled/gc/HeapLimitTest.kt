package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I8Array
import io.github.charlietap.chasm.runtime.execution.AllocationMeter
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.StorageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeapLimitTest {

    private val bytesRtt = Rtt(0, "bytes", fakeEngine(), null, ArrayStorageLayout(I8_ELEMENT, ArrayElement.I8))
    private val roots = ListedRoots()

    @Test
    fun `a store within its headroom is not walked`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        meter.remaining -= 100

        assertTrue(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertTrue(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(0, roots.walks)
    }

    @Test
    fun `an exit past the headroom walks and resets it`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(48))
        meter.remaining -= 101

        assertTrue(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(52L, meter.remaining)
        assertEquals(1, roots.walks)
    }

    @Test
    fun `an exit over the limit is refused`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(112))
        meter.remaining -= 101

        assertFalse(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(-12L, meter.remaining)
    }

    @Test
    fun `the entry after a refused exit is admitted when nothing was allocated`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(112))
        meter.remaining -= 101
        heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null)

        assertTrue(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(1, roots.walks)

        assertFalse(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(2, roots.walks)
    }

    @Test
    fun `a store recovers at the exit after its roots are cleared`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(112))
        meter.remaining -= 101
        heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null)

        roots.references.clear()

        assertTrue(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertTrue(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(100L, meter.remaining)
    }

    @Test
    fun `an allocation after a refused exit makes the next entry walk`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(112))
        meter.remaining -= 101
        heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null)
        val walks = roots.walks

        meter.remaining -= 16

        assertFalse(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(walks + 1, roots.walks)
    }

    @Test
    fun `a refused entry is walked again`() {

        val meter = AllocationMeter(100)
        val heapLimit = HeapLimit(100, meter, roots, OwnerOfEveryGuestObject())
        roots.references.add(array(112))
        meter.remaining -= 101

        assertFalse(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertFalse(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(2, roots.walks)
    }

    @Test
    fun `arguments and results and the escaping exception are roots`() {

        val meter = AllocationMeter(40)
        val heapLimit = HeapLimit(40, meter, roots, OwnerOfEveryGuestObject())
        val references = arrayOf<Any?>(array(32), array(132), array(34))

        meter.remaining -= 41
        assertTrue(heapLimit.admitsExit(references, intArrayOf(0), null))
        assertEquals(8L, meter.remaining)

        meter.remaining -= 9
        assertTrue(heapLimit.admitsEntry(references, intArrayOf(2)))
        assertEquals(6L, meter.remaining)

        meter.remaining -= 7
        val exception = WasmException(store(), 0, LongArray(0), arrayOf(array(32)))
        assertFalse(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, exception))
        assertEquals(40L - 64L - 4L - 32L, meter.remaining)
    }

    @Test
    fun `headroom above two gibibytes neither wraps nor walks`() {

        val meter = AllocationMeter(6 * GIBIBYTE)
        val heapLimit = HeapLimit(6 * GIBIBYTE, meter, roots, OwnerOfEveryGuestObject())

        repeat(5) {
            meter.remaining -= GIBIBYTE
        }

        assertTrue(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertTrue(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(GIBIBYTE, meter.remaining)
        assertEquals(0, roots.walks)
    }

    @Test
    fun `an exit walk that runs out of memory refuses and stays due`() {

        val meter = AllocationMeter(100)
        val exhausted = ExhaustedRoots()
        val heapLimit = HeapLimit(100, meter, exhausted, OwnerOfEveryGuestObject())
        meter.remaining -= 101

        assertFalse(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(-1L, meter.remaining)

        assertTrue(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(1, exhausted.walks)

        assertFalse(heapLimit.admitsExit(NO_REFERENCES, NO_SLOTS, null))
        assertEquals(2, exhausted.walks)
    }

    @Test
    fun `an entry walk that runs out of memory refuses and stays due`() {

        val meter = AllocationMeter(100)
        val exhausted = ExhaustedRoots()
        val heapLimit = HeapLimit(100, meter, exhausted, OwnerOfEveryGuestObject())
        meter.remaining -= 101

        assertFalse(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(-1L, meter.remaining)

        assertFalse(heapLimit.admitsEntry(NO_REFERENCES, NO_SLOTS))
        assertEquals(2, exhausted.walks)
    }

    private fun array(bytes: Int): I8Array {
        return I8Array(bytesRtt, ByteArray(bytes - ARRAY_HEADER_BYTES))
    }

    private class ListedRoots : StoreRoots {

        val references = ArrayList<Any?>()
        var walks = 0

        override fun visitRoots(visitor: ReferenceVisitor) {
            walks++
            for (reference in references) {
                visitor.visit(reference)
            }
        }
    }

    private class ExhaustedRoots : StoreRoots {

        var walks = 0

        override fun visitRoots(visitor: ReferenceVisitor) {
            walks++
            throw OutOfMemoryError()
        }
    }

    private companion object {
        const val ARRAY_HEADER_BYTES = 32
        const val GIBIBYTE = 1L shl 30
        val NO_REFERENCES = arrayOfNulls<Any>(0)
        val NO_SLOTS = IntArray(0)
        val I8_ELEMENT = FieldType(StorageType.Packed(PackedType.I8), Mutability.Var)
    }
}
