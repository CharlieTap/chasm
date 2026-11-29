package io.github.charlietap.chasm.embedding

import io.github.charlietap.chasm.embedding.fixture.INSTANCE_MODULE
import io.github.charlietap.chasm.embedding.fixture.collectPlatformGarbage
import io.github.charlietap.chasm.embedding.fixture.instantiate
import io.github.charlietap.chasm.embedding.fixture.interpreterStore
import io.github.charlietap.chasm.embedding.fixture.registerArrayType
import io.github.charlietap.chasm.embedding.global.readGlobalReference
import io.github.charlietap.chasm.embedding.internal.PlatformWeakReference
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.writeInt
import io.github.charlietap.chasm.embedding.reference.allocateNumericArray
import io.github.charlietap.chasm.embedding.reference.arrayLength
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.PreparedFunction
import io.github.charlietap.chasm.embedding.shapes.getOrNull
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.mutableFieldType
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.reference.ArrayReference
import io.github.charlietap.chasm.runtime.memory.LinearMemory
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

class StoreLifetimeTest {

    @Test
    fun `a store and its memory are collected once nothing refers to them`() {

        val graph = forgottenStore()

        awaitCollected(graph.runtime)
        awaitCollected(graph.backing)

        assertNull(graph.runtime.get())
        assertNull(graph.backing.get())
    }

    @Test
    fun `an instantiated store and its memory are collected once nothing refers to them`() = runTest {

        val graph = forgottenInstantiatedStore()

        awaitCollected(graph.runtime)
        awaitCollected(graph.backing)

        assertNull(graph.runtime.get())
        assertNull(graph.backing.get())
    }

    @Test
    fun `a memory handle keeps its store and memory`() {

        val held = storeWithMemory()

        awaitUnrelatedStoreCollected()

        assertNotNull(held.graph.runtime.get())
        assertNotNull(held.graph.backing.get())
        writeInt(held.handle, 3, 42)
        assertEquals(42, readInt(held.handle, 3))
    }

    @Test
    fun `an instance handle keeps its store and memory`() = runTest {

        val held = instantiatedStore()

        awaitUnrelatedStoreCollected()

        assertNotNull(held.graph.runtime.get())
        assertNotNull(held.graph.backing.get())
        val memory = assertNotNull(exports(held.handle).memory("memory"))
        writeInt(memory, 3, 42)
        assertEquals(42, readInt(memory, 3))
    }

    @Test
    fun `a prepared function keeps its store and memory`() = runTest {

        val held = preparedFunction()

        awaitUnrelatedStoreCollected()

        assertNotNull(held.graph.runtime.get())
        assertNotNull(held.graph.backing.get())
        assertIs<ChasmResult.Error<*>>(held.handle())
    }

    @Test
    fun `an array reference keeps its store and memory`() {

        val held = arrayReference()

        awaitUnrelatedStoreCollected()

        assertNotNull(held.graph.runtime.get())
        assertNotNull(held.graph.backing.get())
        assertEquals(1, arrayLength(held.handle))
    }

    @Test
    fun `a host object held by a guest global lives while its store is reachable`() {

        val held = externGlobal()

        awaitUnrelatedStoreCollected()

        val hostValue = assertNotNull(held.hostValue.get())
        assertSame(hostValue, readGlobalReference(held.global))
    }

    @Test
    fun `a host object held by a guest global is collected with its store`() {

        val hostValue = forgottenHostValue()

        awaitCollected(hostValue)

        assertNull(hostValue.get())
    }

    private fun storeWithMemory(): Held<Memory> {

        val runtime = store()
        val handle = memory(interpreterStore(runtime), memoryType(limits = limits(min = 1u, max = 1u)))

        return Held(graphOf(runtime), handle)
    }

    private fun forgottenStore(): StoreGraph {
        return storeWithMemory().graph
    }

    private suspend fun instantiatedStore(): Held<Instance> {

        val runtime = store()
        val handle = instantiate(interpreterStore(runtime), INSTANCE_MODULE)

        return Held(graphOf(runtime), handle)
    }

    private suspend fun forgottenInstantiatedStore(): StoreGraph {
        return instantiatedStore().graph
    }

    private suspend fun preparedFunction(): Held<PreparedFunction> {

        val instantiated = instantiatedStore()
        val prepared = assertNotNull(prepareFunction(instantiated.handle, "trap").getOrNull())

        return Held(instantiated.graph, prepared)
    }

    private fun arrayReference(): Held<ArrayReference> {

        val runtime = store()
        val store = interpreterStore(runtime)
        memory(store, memoryType(limits = limits(min = 1u, max = 1u)))
        val i32Field = mutableFieldType(storageType = valueStorageType(i32ValueType()), mutability = varMutability())
        val array = allocateNumericArray(store, registerArrayType(runtime, i32Field), 1, 0L)

        return Held(graphOf(runtime), array)
    }

    private fun externGlobal(): HeldExtern {

        val hostValue = HostValue("Saria")
        val global = global(
            store = interpreterStore(),
            type = GlobalType(ValueType.Reference(ReferenceType.RefNull(AbstractHeapType.Extern)), Mutability.Var),
            value = ReferenceValue.Extern(hostValue),
        )

        return HeldExtern(PlatformWeakReference(hostValue), global)
    }

    private fun forgottenHostValue(): PlatformWeakReference<HostValue> {
        return externGlobal().hostValue
    }

    private fun graphOf(runtime: RuntimeStore): StoreGraph {
        return StoreGraph(PlatformWeakReference(runtime), PlatformWeakReference(runtime.memories.single().data))
    }

    private fun awaitUnrelatedStoreCollected() {

        val unrelated = forgottenStore().runtime

        awaitCollected(unrelated)

        assertNull(unrelated.get())
    }

    private fun <T : Any> awaitCollected(reference: PlatformWeakReference<T>) {
        var attempts = 0
        while (!isCollected(reference) && attempts < COLLECTION_ATTEMPTS) {
            collectPlatformGarbage()
            attempts++
        }
    }

    private fun <T : Any> isCollected(reference: PlatformWeakReference<T>): Boolean {
        return reference.get() == null
    }

    private class StoreGraph(
        val runtime: PlatformWeakReference<RuntimeStore>,
        val backing: PlatformWeakReference<LinearMemory>,
    )

    private class Held<T>(
        val graph: StoreGraph,
        val handle: T,
    )

    private class HeldExtern(
        val hostValue: PlatformWeakReference<HostValue>,
        val global: Global,
    )

    private class HostValue(val name: String)

    private companion object {
        const val COLLECTION_ATTEMPTS = 20
    }
}
