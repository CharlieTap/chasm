package io.github.charlietap.chasm.runtime.instance

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.function.WasmFunctionCallStrategy
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.type.table.RTT

@InternalChasmApi
sealed class FunctionInstance {

    abstract val rtt: RTT
    abstract val parameterCount: Int
    abstract val resultCount: Int

    data class WasmFunction(
        override val rtt: RTT,
        override val parameterCount: Int,
        override val resultCount: Int,
        val module: ModuleInstance,
        val callStrategy: WasmFunctionCallStrategy,
    ) : FunctionInstance()

    data class HostFunction(
        override val rtt: RTT,
        override val parameterCount: Int,
        override val resultCount: Int,
        val function: RawHostFunction,
    ) : FunctionInstance()
}
