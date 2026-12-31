package io.github.charlietap.chasm.executor.instantiator.allocation.function

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.addFunctionAddress
import io.github.charlietap.chasm.runtime.function.WasmFunctionCallStrategy
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeWord

internal typealias WasmFunctionAllocator = (ModuleDeclarations, ModuleInstance, Int, Store) -> Result<Unit, ModuleTrapError>

internal fun WasmFunctionAllocator(
    module: ModuleDeclarations,
    moduleInstance: ModuleInstance,
    typeIndex: Int,
    store: Store,
): Result<Unit, ModuleTrapError> = binding {

    val id = module.types.id(typeIndex)
    if (id == TypeWord.UNKNOWN_ID || module.types.table.compositeKind(id) != CompositeKind.Function) {
        Err(InstantiationError.FailedToResolveFunctionType(Index.TypeIndex(typeIndex.toUInt()))).bind<Unit>()
    }

    val parameterCount = module.types.table.parameterCount(id)
    val resultCount = module.types.table.resultCount(id)

    // Function bodies may reference functions with higher indices, so allocate every
    // function instance before compiling any body.
    val instance = FunctionInstance.WasmFunction(
        rtt = moduleInstance.types.rtt(typeIndex),
        parameterCount = parameterCount,
        resultCount = resultCount,
        module = moduleInstance,
        callStrategy = WasmFunctionCallStrategy(
            interfaceSlotCount = maxOf(parameterCount, resultCount),
        ),
    )
    store.functions.add(instance)
    moduleInstance.addFunctionAddress(Address.Function(store.functions.size - 1))
}
