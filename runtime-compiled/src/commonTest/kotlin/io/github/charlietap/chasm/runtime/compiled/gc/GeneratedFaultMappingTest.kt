package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.internal.CompiledInstantiator
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.compiled.internal.StoreModuleNames
import io.github.charlietap.chasm.compiled.internal.instantiation.compiledModuleInstantiator
import io.github.charlietap.chasm.embedding.compiled.internal.ManagedStoreEngine
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.runtime.compiled.CODE_CLASS_PREFIX
import io.github.charlietap.chasm.runtime.diagnostic.CompiledFrames
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

class GeneratedFaultMappingTest {

    @Test
    fun `a fault raised in class tier code is not mapped to a trap`() {

        val module = generate(fixture(FIXTURE)).compiledModule()
        val payload = module._payload() as CompiledModulePayload
        val storeRuntime = StoreRuntime(RuntimeStore(config = payload.config))
        val managedStore = ManagedStore(storeRuntime.store)
        val store = ManagedStoreEngine(storeRuntime, managedStore) { instances ->
            CompiledInstantiator(payload, storeRuntime, managedStore, managedStore.types.registry, instances, StoreModuleNames(), compiledModuleInstantiator())
        }.store
        runBlocking { instance(store, module) }.expect("$FIXTURE instantiates")

        val frame = StackTraceElement("${payload.classPrefix}${CODE_CLASS_PREFIX}0", FAULTING_METHOD, null, 1)
        val frames = storeRuntime.store.functions.firstNotNullOf { function -> (function as? FunctionInstance.WasmFunction)?.module?.compiledFrames }

        assertNotEquals(CompiledFrames.NOT_COMPILED, frames.function(frame.className, frame.methodName))
        assertFalse(mapsGeneratedFault(storeRuntime.store, frame))
    }

    private companion object {
        const val FIXTURE = "add"
        const val FAULTING_METHOD = "f0"
    }
}
