package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.addFunctionAddress
import io.github.charlietap.chasm.runtime.function.WasmFunctionCallStrategy
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.type.ext.functionType

internal class FunctionAllocator {

    fun allocate(scope: InstantiationScope): Result<Unit, ModuleTrapError> {

        val plan = scope.plan
        val store = scope.store
        val imported = plan.functionTypes.size - plan.definedFunctionCount

        for (index in imported until plan.functionTypes.size) {
            val typeIndex = plan.functionTypes[index]
            val functionType = scope.declared.types.definedTypes[typeIndex].functionType()
                ?: return Err(InstantiationError.FailedToResolveFunctionType(Index.TypeIndex(typeIndex.toUInt())))
            val function = FunctionInstance.WasmFunction(
                rtt = scope.runtimeTypes[typeIndex],
                functionType = functionType,
                module = scope.instance,
                callStrategy = WasmFunctionCallStrategy(
                    interfaceSlotCount = maxOf(functionType.params.types.size, functionType.results.types.size),
                ),
            )

            store.functions.add(function)
            scope.instance.addFunctionAddress(Address.Function(store.functions.size - 1))
        }

        return Ok(Unit)
    }
}
