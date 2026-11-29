package io.github.charlietap.chasm.embedding.compiled.internal

import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.writeInt
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.memory.LinearMemory
import io.github.charlietap.chasm.runtime.store.Store
import java.lang.ref.WeakReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class StoreCollectionTest {

    @Test
    fun `a compiled store and its memory are collected once nothing refers to them`() {

        val graph = forgottenStore()

        awaitCollected(graph.runtime)
        awaitCollected(graph.backing)

        assertNull(graph.runtime.get())
        assertNull(graph.backing.get())
    }

    @Test
    fun `a memory handle keeps its compiled store and memory`() {

        val held = storeWithMemory()
        val unrelated = forgottenStore().runtime

        awaitCollected(unrelated)

        assertNull(unrelated.get())
        assertNotNull(held.graph.runtime.get())
        assertNotNull(held.graph.backing.get())
        writeInt(held.handle, 3, 42)
        assertEquals(42, readInt(held.handle, 3))
    }

    private fun forgottenStore(): StoreGraph {
        return storeWithMemory().graph
    }

    private fun storeWithMemory(): HeldMemory {

        val store = Store()
        val engine = ManagedStoreEngine(StoreRuntime(store), ManagedStore(store)) { instances ->
            FakeManagedInstantiator(instances, store.config, moduleInstance())
        }
        val memory = engine.memory(memoryType(limits = limits(min = 1u, max = 1u)))
        val graph = StoreGraph(WeakReference(store), WeakReference(store.memories.single().data))

        return HeldMemory(graph, memory)
    }

    private fun awaitCollected(reference: WeakReference<*>) {
        var attempts = 0
        while (reference.get() != null && attempts < COLLECTION_ATTEMPTS) {
            System.gc()
            Thread.sleep(COLLECTION_PAUSE_MILLIS)
            attempts++
        }
    }

    private class StoreGraph(
        val runtime: WeakReference<Store>,
        val backing: WeakReference<LinearMemory>,
    )

    private class HeldMemory(
        val graph: StoreGraph,
        val handle: Memory,
    )

    private companion object {
        const val COLLECTION_ATTEMPTS = 20
        const val COLLECTION_PAUSE_MILLIS = 50L
    }
}
