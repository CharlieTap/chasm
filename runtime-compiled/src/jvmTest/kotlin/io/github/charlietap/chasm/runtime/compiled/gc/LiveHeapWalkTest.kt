package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.fixture.runtime.instance.elementInstance
import io.github.charlietap.chasm.fixture.runtime.instance.hostFunctionInstance
import io.github.charlietap.chasm.fixture.runtime.instance.tableInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I64Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I8Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.RefArray
import io.github.charlietap.chasm.runtime.compiled.gc.storage.Struct_I0_R1__R
import io.github.charlietap.chasm.runtime.compiled.gc.storage.Struct_I23_R18__I_II_II_IRx18_Spill
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.ValueType
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveHeapWalkTest {

    private val nodeLayout = StructStorageLayout(listOf(StorageField(NEXT, listOf(StorageLane(0, false)))), bytes = NODE_BYTES) { rtt -> Struct_I0_R1__R(rtt) }
    private val nodeRtt = Rtt(0, "node", fakeEngine(), null, nodeLayout)
    private val bytesRtt = Rtt(1, "bytes", fakeEngine(), null, ArrayStorageLayout(I8_ELEMENT, ArrayElement.I8))
    private val longsRtt = Rtt(2, "longs", fakeEngine(), null, ArrayStorageLayout(I64_ELEMENT, ArrayElement.I64))
    private val referencesRtt = Rtt(3, "references", fakeEngine(), null, ArrayStorageLayout(NEXT, ArrayElement.REFERENCE))
    private val spilledLayout = StructStorageLayout(listOf(StorageField(NEXT, listOf(StorageLane(0, true)))), bytes = SPILLED_BYTES) { rtt -> Struct_I23_R18__I_II_II_IRx18_Spill(rtt) }
    private val spilledRtt = Rtt(4, "spilled", fakeEngine(), null, spilledLayout)

    @Test
    fun `a cycle is counted once and the walk ends`() {

        val first = node(null)
        val second = node(first)
        first.r0 = second

        assertEquals(2L * NODE_BYTES, liveBytes(first))
    }

    @Test
    fun `a subgraph shared by two roots is counted once`() {

        val shared = node(null)

        assertEquals(3L * NODE_BYTES, liveBytes(node(shared), node(shared)))
    }

    @Test
    fun `a primitive array is sized from its length`() {

        val longs = I64Array(longsRtt, LongArray(1_000))

        assertEquals(32L + 8_000L, liveBytes(longs))
    }

    @Test
    fun `a reference array counts itself and what its elements reach`() {

        val elements = RefArray(referencesRtt, arrayOf(node(null), null, I8Array(bytesRtt, ByteArray(10))))

        assertEquals(32L + 12L + NODE_BYTES + 42L, liveBytes(elements))
    }

    @Test
    fun `a list of one hundred thousand nodes does not overflow the stack`() {

        var head: Struct_I0_R1__R? = null
        repeat(100_000) {
            head = node(head)
        }

        assertEquals(100_000L * NODE_BYTES, liveBytes(head))
    }

    @Test
    fun `an exception counts its payload and follows its references`() {

        val exception = WasmException(store(), 0, LongArray(2), arrayOf(node(null)))

        assertEquals(64L + 16L + 4L + NODE_BYTES, liveBytes(exception))
    }

    @Test
    fun `an i31 counts sixteen bytes for each object`() {

        val i31 = I31Reference(7)

        assertEquals(16L, liveBytes(i31, i31))
        assertEquals(32L, liveBytes(I31Reference(7), I31Reference(7)))
    }

    @Test
    fun `host values and functions are neither counted nor followed`() {

        val function = ManagedFunction(hostFunctionInstance(), 0, 0, fakeEngine())
        val elements = RefArray(referencesRtt, arrayOf(Any(), "host", function))

        assertEquals(32L + 12L, liveBytes(elements))
    }

    @Test
    fun `an object the owner rejects is neither counted nor followed`() {

        val rejected = node(node(null))
        val walk = LiveHeapWalk(RejectingOwner(rejected, OwnerOfEveryGuestObject()))

        walk.visit(node(rejected))

        assertEquals(NODE_BYTES.toLong(), walk.liveBytes())
    }

    @Test
    fun `a struct with spilled references follows them`() {

        val struct = Struct_I23_R18__I_II_II_IRx18_Spill(spilledRtt)
        struct.spilledReferences = arrayOf(node(null))

        assertEquals(SPILLED_BYTES.toLong() + NODE_BYTES, liveBytes(struct))
    }

    @Test
    fun `tables and segments and the pending exception are roots`() {

        val table = tableInstance()
        val element = elementInstance()
        val store = store(elements = mutableListOf(element), tables = mutableListOf(table))
        val managedStore = ManagedStore(store).apply { engine = fakeEngine() }

        managedStore.referenceTable(table).elements = arrayOf(node(null))
        managedStore.referenceSegment(element).elements = arrayOf(node(null))
        managedStore.pending.publish(WasmException(store, 0, LongArray(0), arrayOf(node(null))))

        val walk = LiveHeapWalk(OwnerOfEveryGuestObject())
        managedStore.visitRoots(walk)

        assertEquals(3L * NODE_BYTES + 64L + 4L, walk.liveBytes())
    }

    private fun node(next: Any?): Struct_I0_R1__R {

        val node = Struct_I0_R1__R(nodeRtt)
        node.r0 = next

        return node
    }

    private fun liveBytes(vararg roots: Any?): Long {

        val walk = LiveHeapWalk(OwnerOfEveryGuestObject())
        for (root in roots) {
            walk.visit(root)
        }

        return walk.liveBytes()
    }

    private class RejectingOwner(
        private val rejected: Any,
        private val owner: GuestObjectOwner,
    ) : GuestObjectOwner {

        override fun owns(reference: Any): Boolean {
            return reference !== rejected && owner.owns(reference)
        }
    }

    private companion object {
        const val NODE_BYTES = 16
        const val SPILLED_BYTES = 200
        val NEXT = FieldType(StorageType.Value(ValueType.Reference(ReferenceType.RefNull(AbstractHeapType.Any))), Mutability.Var)
        val I8_ELEMENT = FieldType(StorageType.Packed(PackedType.I8), Mutability.Var)
        val I64_ELEMENT = FieldType(StorageType.Value(ValueType.Number(NumberType.I64)), Mutability.Var)
    }
}
