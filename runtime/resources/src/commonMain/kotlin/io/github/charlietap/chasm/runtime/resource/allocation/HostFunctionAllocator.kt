package io.github.charlietap.chasm.runtime.resource.allocation

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.RTT

@InternalChasmApi
typealias HostFunctionAllocator = (Store, RTT, RawHostFunction) -> ExternalValue.Function

@InternalChasmApi
fun HostFunctionAllocator(
    store: Store,
    type: RTT,
    function: RawHostFunction,
): ExternalValue.Function {

    val instance = FunctionInstance.HostFunction(
        rtt = type,
        parameterCount = store.types.table.parameterCount(type.value),
        resultCount = store.types.table.resultCount(type.value),
        function = function,
    )
    store.functions.add(instance)
    val address = Address.Function(store.functions.size - 1)

    return ExternalValue.Function(address)
}
