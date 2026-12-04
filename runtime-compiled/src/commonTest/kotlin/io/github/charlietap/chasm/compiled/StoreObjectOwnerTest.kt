@file:OptIn(UnsafeHostApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.internal.CompiledInstantiator
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.compiled.internal.StoreModuleNames
import io.github.charlietap.chasm.compiled.internal.instantiation.compiledModuleInstantiator
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.compiled.internal.ManagedStoreEngine
import io.github.charlietap.chasm.embedding.dsl.FunctionTypeBuilder
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.global.unsafeWriteGlobalReference
import io.github.charlietap.chasm.embedding.global.writeGlobalReference
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Table
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.table.writeTableElements
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.UnsafeHostApi
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

class StoreObjectOwnerTest {

    @Test
    fun `a checked write of another store's struct is refused`() {

        val first = instantiate(1.MB)
        val second = instantiate(null)
        val node = chain(second, 1, 1)

        assertFailsWith<IllegalArgumentException> { writeGlobalReference(global(first, "head"), node.reference) }
        assertFailsWith<IllegalArgumentException> { writeGlobalReference(global(first, "extern"), node.reference) }
        assertIs<ChasmResult.Error<*>>(invoke(first.instance, "adopt", listOf(node)))
        assertIs<ChasmResult.Error<*>>(invoke(first.instance, "adopt-extern", listOf(ReferenceValue.Extern(node.reference))))
    }

    @Test
    fun `another store's graph reached through an unchecked write is neither counted nor followed`() {

        val first = instantiate(1.MB)
        val second = instantiate(null)
        val node = chain(second, RETAINED_COUNT, RETAINED_LENGTH)

        unsafeWriteGlobalReference(global(first, "head"), node.reference)

        assertTrue(walkAdmits(first))
        assertEquals(1.MB.value - INITIALIZER_BYTES, first.runtime.allocation.remaining)
    }

    @Test
    fun `an i31 made by the host counts sixteen bytes once the store reaches it`() {

        val limited = instantiate(1.MB)
        val references = Array<Any?>(I31_COUNT) { index -> I31Reference(index) }

        assertTrue(walkAdmits(limited))

        writeTableElements(table(limited, "i31s"), 0, references)

        assertFalse(walkAdmits(limited))
        assertEquals(1.MB.value - INITIALIZER_BYTES - I31_COUNT * I31_BYTES, limited.runtime.allocation.remaining)
    }

    private fun instantiate(gcHeap: Bytes?): LimitedStore {

        val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = gcHeap)))
        val module = generate(fixture(HEAP_LIMIT), JvmOptions(runtime = config)).compiledModule()
        val payload = module._payload() as CompiledModulePayload
        val storeRuntime = StoreRuntime(RuntimeStore(config = payload.config))
        val managedStore = ManagedStore(storeRuntime.store)
        val store = ManagedStoreEngine(storeRuntime, managedStore) { instances ->
            CompiledInstantiator(payload, storeRuntime, managedStore, managedStore.types.registry, instances, StoreModuleNames(), compiledModuleInstantiator())
        }.store

        val noop = function(store, FunctionTypeBuilder().build(), HostFunction { _, _ -> })
        val imports = listOf(Import("host", "reenter", noop), Import("host", "fail", noop))
        val instance = runBlocking { instance(store, module, imports) }.expect("heap_limit instantiates")

        return LimitedStore(storeRuntime.store, managedStore, instance)
    }

    private fun walkAdmits(store: LimitedStore): Boolean {

        store.runtime.allocation.remaining = SPENT_HEADROOM
        val heapLimit = checkNotNull(store.managedStore.heapLimit)

        return heapLimit.admitsExit(arrayOfNulls(0), IntArray(0), null)
    }

    private fun chain(
        store: LimitedStore,
        count: Int,
        length: Int,
    ): ReferenceValue.Struct {
        return assertIs<ReferenceValue.Struct>(invoke(store.instance, "chain", listOf(I32(count), I32(length))).expect("chain").single())
    }

    private fun global(
        store: LimitedStore,
        name: String,
    ): Global {
        return checkNotNull(exports(store.instance).global(name))
    }

    private fun table(
        store: LimitedStore,
        name: String,
    ): Table {
        return checkNotNull(exports(store.instance).table(name))
    }

    private class LimitedStore(
        val runtime: RuntimeStore,
        val managedStore: ManagedStore,
        val instance: Instance,
    )

    private companion object {
        const val HEAP_LIMIT = "heap_limit"
        const val RETAINED_COUNT = 512
        const val RETAINED_LENGTH = 4096
        const val I31_COUNT = 100_000
        const val I31_BYTES = 16L
        const val INITIALIZER_BYTES = 66L
        const val SPENT_HEADROOM = -1L
    }
}
