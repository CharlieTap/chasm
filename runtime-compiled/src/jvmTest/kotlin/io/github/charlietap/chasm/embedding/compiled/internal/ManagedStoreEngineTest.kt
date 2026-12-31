package io.github.charlietap.chasm.embedding.compiled.internal

import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes._module
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.fixture.ast.value.nameValue
import io.github.charlietap.chasm.fixture.runtime.instance.exportInstance
import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.functionExternalValue
import io.github.charlietap.chasm.fixture.runtime.instance.hostFunctionInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.store.Store
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ManagedStoreEngineTest {

    @Test
    fun `instance asks the instantiator and keeps one function for each export`() {
        runTest {

            val store = Store()
            store.functions.add(hostFunctionInstance(store.types.rtt(definedType())))
            val export = exportInstance(nameValue("run"), functionExternalValue(functionAddress(0)))
            val moduleInstance = moduleInstance(functionAddresses = mutableListOf(functionAddress(0)), exports = mutableListOf(export))
            val module = _module(emptyList(), emptyList(), Any())

            lateinit var instantiator: FakeManagedInstantiator
            val engine = ManagedStoreEngine(StoreRuntime(store), ManagedStore(store)) { instances ->
                FakeManagedInstantiator(instances, store.config, moduleInstance).also { created -> instantiator = created }
            }

            val instance = engine.instance(module, emptyList()).expect("instantiates")

            assertEquals(listOf(module), instantiator.requests)
            assertSame(engine.instanceOf(moduleInstance), instance)
            assertSame(function(instance, "run"), function(instance, "run"))
        }
    }

    @Test
    fun `instance returns the instantiator's error and registers no instance`() {
        runTest {

            val store = Store()
            store.functions.add(hostFunctionInstance())
            val export = exportInstance(nameValue("run"), functionExternalValue(functionAddress(0)))
            val moduleInstance = moduleInstance(functionAddresses = mutableListOf(functionAddress(0)), exports = mutableListOf(export))
            val module = _module(emptyList(), emptyList(), Any())
            val failure = ExecutionError.Unsupported("the instantiator refused the module")

            val engine = ManagedStoreEngine(StoreRuntime(store), ManagedStore(store)) { instances ->
                FakeManagedInstantiator(instances, store.config, moduleInstance, failure)
            }

            val result = engine.instance(module, emptyList())

            assertEquals(ChasmResult.Error(failure), result)
            assertNull(moduleInstance.compiledInstance)
        }
    }
}
