package io.github.charlietap.chasm.fixture.runtime.instance

import io.github.charlietap.chasm.fixture.runtime.function.RuntimeFunction
import io.github.charlietap.chasm.fixture.runtime.function.runtimeFunction
import io.github.charlietap.chasm.fixture.runtime.type.rtt
import io.github.charlietap.chasm.runtime.function.WasmFunctionCallStrategy
import io.github.charlietap.chasm.runtime.function.classifyLocalInitialization
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.type.table.RTT

fun functionInstance(): FunctionInstance = hostFunctionInstance()

fun hostFunctionInstance(
    rtt: RTT = rtt(),
    parameterCount: Int = 0,
    resultCount: Int = 0,
    function: RawHostFunction = RawHostFunction { _, _ -> },
) = FunctionInstance.HostFunction(
    rtt = rtt,
    parameterCount = parameterCount,
    resultCount = resultCount,
    function = function,
)

fun wasmFunctionInstance(
    rtt: RTT = rtt(),
    parameterCount: Int = 0,
    resultCount: Int = 0,
    module: ModuleInstance = moduleInstance(),
    function: RuntimeFunction = runtimeFunction(),
) = FunctionInstance.WasmFunction(
    rtt = rtt,
    parameterCount = parameterCount,
    resultCount = resultCount,
    module = module,
    callStrategy = WasmFunctionCallStrategy(
        interfaceSlotCount = maxOf(parameterCount, resultCount),
        entryIp = function.body.entryIp,
        frameSlots = function.frameSlots,
        localInitialization = classifyLocalInitialization(function.locals),
    ),
)
