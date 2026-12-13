@file:OptIn(UnsafeHostApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.internal.CompiledInstantiator
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.compiled.internal.StoreModuleNames
import io.github.charlietap.chasm.compiled.internal.instantiation.compiledModuleInstantiator
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.compiled.internal.ManagedStoreEngine
import io.github.charlietap.chasm.embedding.compiled.unsafeAllocateArray
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.reference.createException
import io.github.charlietap.chasm.embedding.reference.runtimeType
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.host.UnsafeHostApi
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

class AllocationChargeTest {

    @Test
    fun `a guest throw debits its exception`() {

        val limited = instantiate()

        val result = function(limited.instance, "throw")(listOf(I32(1)))

        assertIs<ExecutionError.Thrown>(assertIs<ChasmResult.Error<*>>(result).error)
        assertEquals(LIMIT.value - GUEST_EXCEPTION_BYTES, limited.runtime.allocation.remaining)
    }

    @Test
    fun `a host exception debits its payload`() {

        val limited = instantiate()
        val tag = checkNotNull(exports(limited.instance).tag("failure"))

        createException(tag, longArrayOf(1L), arrayOfNulls(1))

        assertEquals(LIMIT.value - HOST_EXCEPTION_BYTES, limited.runtime.allocation.remaining)
    }

    @Test
    fun `an adopted array debits its storage`() {

        val limited = instantiate()

        unsafeAllocateArray(limited.store, runtimeType(limited.instance, BYTES_TYPE), ByteArray(ADOPTED_LENGTH))

        assertEquals(LIMIT.value - ADOPTED_BYTES, limited.runtime.allocation.remaining)
    }

    @Test
    fun `an adopted array of every storage kind debits its own length`() {

        val limited = instantiate()
        val adoptions = listOf<Pair<Long, () -> Unit>>(
            64L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 1), CharArray(ADOPTED_LENGTH)) },
            96L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 2), IntArray(ADOPTED_LENGTH)) },
            160L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 3), LongArray(ADOPTED_LENGTH)) },
            96L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 4), FloatArray(ADOPTED_LENGTH)) },
            160L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 5), DoubleArray(ADOPTED_LENGTH)) },
            96L to { unsafeAllocateArray(limited.store, runtimeType(limited.instance, 6), arrayOfNulls<Any>(ADOPTED_LENGTH)) },
        )

        adoptions.forEachIndexed { index, (bytes, adopt) ->
            val remaining = limited.runtime.allocation.remaining
            adopt()
            assertEquals(remaining - bytes, limited.runtime.allocation.remaining, "adoption $index")
        }
    }

    private fun instantiate(): ChargedStore {

        val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = LIMIT)))
        val module = generate(fixture(HEAP_LIMIT_CHARGES), JvmOptions(runtime = config)).compiledModule()
        val payload = module._payload() as CompiledModulePayload
        val storeRuntime = StoreRuntime(RuntimeStore(config = payload.config))
        val managedStore = ManagedStore(storeRuntime.store)
        val store = ManagedStoreEngine(storeRuntime, managedStore) { instances ->
            CompiledInstantiator(payload, storeRuntime, managedStore, managedStore.types.registry, instances, StoreModuleNames(), compiledModuleInstantiator())
        }.store
        val instance = runBlocking { instance(store, module, emptyList()) }.expect("heap_limit_charges instantiates")

        return ChargedStore(storeRuntime.store, store, instance)
    }

    private class ChargedStore(
        val runtime: RuntimeStore,
        val store: Store,
        val instance: Instance,
    )

    private companion object {
        const val HEAP_LIMIT_CHARGES = "heap_limit_charges"
        const val BYTES_TYPE = 0
        const val ADOPTED_LENGTH = 16
        const val ADOPTED_BYTES = 48L
        const val GUEST_EXCEPTION_BYTES = 72L
        const val HOST_EXCEPTION_BYTES = 76L
        val LIMIT = 1.MB
    }
}
