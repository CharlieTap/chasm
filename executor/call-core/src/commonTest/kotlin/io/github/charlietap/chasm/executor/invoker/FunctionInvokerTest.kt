package io.github.charlietap.chasm.executor.invoker

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.fixture.config.runtimeConfig
import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.hostFunctionInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.instance.wasmFunctionInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.runtime.type.rtt
import io.github.charlietap.chasm.fixture.runtime.value.i32
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.execution.ExecutionContext
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.host.RawHostModuleInstance
import io.github.charlietap.chasm.runtime.host.RawHostResources
import io.github.charlietap.chasm.runtime.host.raise
import io.github.charlietap.chasm.runtime.host.withExceptions
import io.github.charlietap.chasm.runtime.host.withTag
import io.github.charlietap.chasm.runtime.value.ExecutionValue
import kotlin.contextOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FunctionInvokerTest {

    @Test
    fun `can invoke a function and return a result`() {

        val config = runtimeConfig()
        val params = mutableListOf<ExecutionValue>(i32(117))
        val address = functionAddress(0)
        val moduleInstance = moduleInstance(
            functionAddresses = mutableListOf(address),
        )
        val store = store()
        val functionInstance = wasmFunctionInstance(
            rtt = store.types.rtt(definedType(functionRecursiveType(functionType(results = resultType(listOf(i32ValueType())))))),
            resultCount = 1,
            module = moduleInstance,
        )
        store.functions += functionInstance

        val wasmFunctionExecutor: WasmFunctionExecutor = { actualConfig, actualStore, actualFunction, actualParams ->
            assertEquals(config, actualConfig)
            assertEquals(store, actualStore)
            assertEquals(functionInstance, actualFunction)
            assertEquals(params, actualParams)
            Ok(listOf(117L))
        }

        val actual = FunctionInvoker(
            config = config,
            store = store,
            instance = moduleInstance,
            function = functionInstance,
            values = params,
            wasmFunctionExecutor = wasmFunctionExecutor,
        )

        assertEquals(Ok(listOf(i32(117))), actual)
    }

    @Test
    fun `new invocation clears the previous pending exception`() {
        val config = runtimeConfig()
        val moduleInstance = moduleInstance()
        val functionInstance = wasmFunctionInstance(module = moduleInstance)
        val runtimeStore = store()
        runtimeStore.heap.setPendingException(117L)
        val wasmFunctionExecutor: WasmFunctionExecutor = { _, _, _, _ -> Ok(emptyList()) }

        FunctionInvoker(
            config = config,
            store = runtimeStore,
            instance = moduleInstance,
            function = functionInstance,
            values = emptyList(),
            wasmFunctionExecutor = wasmFunctionExecutor,
        )

        assertFalse(runtimeStore.heap.hasPending)
    }

    @Test
    fun `can invoke a host function and return a result`() {

        val config = runtimeConfig()
        val params = mutableListOf<ExecutionValue>(i32(117))
        val address = functionAddress(0)
        val moduleInstance = moduleInstance(
            functionAddresses = mutableListOf(address),
        )
        val runtimeStore = store()
        val functionInstance = hostFunctionInstance(
            rtt = runtimeStore.types.rtt(definedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType())))))),
            parameterCount = 1,
            resultCount = 1,
            function = { parameters, results ->
                val caller = contextOf<RawHostModuleInstance>()
                val context = contextOf<RawHostResources>()
                context as ExecutionContext
                assertEquals(config, context.config)
                assertEquals(runtimeStore, context.store)
                assertEquals(moduleInstance, caller)
                assertEquals(117, parameters.readI32(0))
                results.writeI32(0, 118)
            },
        )
        runtimeStore.functions += functionInstance

        val wasmFunctionExecutor: WasmFunctionExecutor = { _, _, _, _ ->
            error("thread executor should not be called for host functions")
        }

        val actual = FunctionInvoker(
            config = config,
            store = runtimeStore,
            instance = moduleInstance,
            address = address,
            values = params,
            wasmFunctionExecutor = wasmFunctionExecutor,
        )

        assertEquals(Ok(listOf(i32(118))), actual)
    }

    @Test
    fun `can directly invoke a resolved host function`() {
        val config = runtimeConfig()
        val params = listOf<ExecutionValue>(i32(117))
        val moduleInstance = moduleInstance()
        val runtimeStore = store()
        val functionInstance = hostFunctionInstance(
            rtt = runtimeStore.types.rtt(definedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType())))))),
            parameterCount = 1,
            resultCount = 1,
        ) { parameters, results ->
            val caller = contextOf<RawHostModuleInstance>()
            val context = contextOf<RawHostResources>()
            context as ExecutionContext
            assertEquals(config, context.config)
            assertEquals(runtimeStore, context.store)
            assertEquals(moduleInstance, caller)
            assertEquals(117, parameters.readI32(0))
            results.writeI32(0, 118)
        }
        val wasmFunctionExecutor: WasmFunctionExecutor = { _, _, _, _ ->
            error("thread executor should not be called for host functions")
        }

        val actual = FunctionInvoker(
            config = config,
            store = runtimeStore,
            instance = moduleInstance,
            function = functionInstance,
            values = params,
            wasmFunctionExecutor = wasmFunctionExecutor,
        )

        assertEquals(Ok(listOf(i32(118))), actual)
    }

    @Test
    fun `directly raised Wasm exception is returned at the host boundary`() {
        val config = runtimeConfig()
        val runtimeStore = store()
        val tagAddress = runtimeStore.heap.registerTag(runtimeStore.types.rtt(definedType(functionRecursiveType())))
        val moduleInstance = moduleInstance(tagAddresses = mutableListOf(tagAddress))
        val functionInstance = hostFunctionInstance(
            function = RawHostFunction { parameters, _ ->
                withExceptions {
                    assertFalse(hasPending)
                }
                withTag(ModuleIndex.TagIndex(0)) {
                    raise(parameters)
                }
            },
        )
        val wasmFunctionExecutor: WasmFunctionExecutor = { _, _, _, _ ->
            error("thread executor should not be called for host functions")
        }

        val actual = FunctionInvoker(
            config = config,
            store = runtimeStore,
            instance = moduleInstance,
            function = functionInstance,
            values = emptyList(),
            wasmFunctionExecutor = wasmFunctionExecutor,
        )

        assertEquals(Err(InvocationError.ThrownException), actual)
        assertTrue(runtimeStore.heap.hasPending)
        val exceptionReference = runtimeStore.heap.takePendingExceptionReference()
        assertEquals(tagAddress, runtimeStore.heap.exceptionTagAddress(exceptionReference))
    }
}
