package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.immutableFieldType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.table.RTT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class RttTableTest {

    @Test
    fun `equal recursive types from two modules get one RTT`() {

        val store = ManagedStore(store()).apply { engine = fakeEngine() }
        val first = rtts(store, listOf(POINT))
        val second = rtts(store, listOf(functionRecursiveType(), POINT))

        assertSame(first[0], second[1])
    }

    @Test
    fun `an RTT's supertypes end with itself at its depth`() {

        val baseType = recursiveType(listOf(openSubType(compositeType = POINT_STRUCT)))
        val middleType = recursiveType(listOf(openSubType(listOf(ConcreteHeapType.Defined(definedType(baseType))), POINT_STRUCT)))
        val leafType = recursiveType(listOf(finalSubType(listOf(ConcreteHeapType.Defined(definedType(middleType))), POINT_STRUCT)))
        val store = ManagedStore(store()).apply { engine = fakeEngine() }

        val rtts = rtts(store, listOf(baseType, middleType, leafType))
        val (base, middle, leaf) = rtts

        assertEquals(listOf(0, 1, 2), rtts.map { rtt -> rtt.depth })
        assertEquals(listOf(base), base.supertypes.toList())
        assertEquals(listOf(base, middle), middle.supertypes.toList())
        assertEquals(listOf(base, middle, leaf), leaf.supertypes.toList())
    }

    @Test
    fun `two stores get different RTTs for one type`() {

        val first = ManagedStore(store()).apply { engine = fakeEngine() }
        val second = ManagedStore(store()).apply { engine = fakeEngine() }

        val firstRtt = rtts(first, listOf(POINT)).single()
        val secondRtt = rtts(second, listOf(POINT)).single()

        assertNotSame(firstRtt, secondRtt)
        assertSame(first.engine, firstRtt.engine)
        assertSame(second.engine, secondRtt.engine)
    }

    @Test
    fun `a type the store does not have is refused`() {

        val store = ManagedStore(store()).apply { engine = fakeEngine() }

        assertFailsWith<IllegalArgumentException> { store.rtts.rtt(0) }
    }

    private fun rtts(
        store: ManagedStore,
        recursiveTypes: List<RecursiveType>,
    ): List<Rtt> {

        val types = checkNotNull(store.withTypes { types -> types.allocate(moduleTypes(recursiveTypes)) })

        return List(types.count) { typeIndex -> store.rtts.rtt(types.rtt(typeIndex).value) }
    }

    private companion object {
        val POINT_STRUCT = structCompositeType(structType(listOf(immutableFieldType(valueStorageType(i32ValueType())))))
        val POINT = recursiveType(listOf(finalSubType(compositeType = POINT_STRUCT)))
    }
}
