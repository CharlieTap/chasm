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
import io.github.charlietap.chasm.type.table.CompositeKind

internal class FunctionAllocator {

    fun allocate(scope: InstantiationScope): Result<Unit, ModuleTrapError> {

        val plan = scope.plan
        val types = scope.declared.types.moduleTypes
        val store = scope.store
        val imported = plan.functionTypes.size - plan.definedFunctionCount

        for (index in imported until plan.functionTypes.size) {
            val typeIndex = plan.functionTypes[index]
            val id = types.id(typeIndex)
            if (types.types.compositeKind(id) != CompositeKind.Function) {
                return Err(InstantiationError.FailedToResolveFunctionType(Index.TypeIndex(typeIndex.toUInt())))
            }

            val parameterCount = types.types.parameterCount(id)
            val resultCount = types.types.resultCount(id)
            val function = FunctionInstance.WasmFunction(
                rtt = scope.instance.types.rtt(typeIndex),
                parameterCount = parameterCount,
                resultCount = resultCount,
                module = scope.instance,
                callStrategy = WasmFunctionCallStrategy(
                    interfaceSlotCount = maxOf(parameterCount, resultCount),
                ),
            )

            store.functions.add(function)
            scope.instance.addFunctionAddress(Address.Function(store.functions.size - 1))
        }

        return Ok(Unit)
    }
}
