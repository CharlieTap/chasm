package io.github.charlietap.chasm.executor.instantiator.allocation.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.InstanceTypes

internal typealias TypeAllocator = (ModuleDeclarations, Store) -> Result<InstanceTypes, InstantiationError>

internal fun TypeAllocator(
    module: ModuleDeclarations,
    store: Store,
): Result<InstanceTypes, InstantiationError> {

    val invalid = module.types.invalid
    if (invalid != null) {
        return Err(InstantiationError.InvalidType(invalid.typeIndex))
    }

    return store.types.allocate(module.types)
        ?.let { types -> Ok(types) }
        ?: Err(InstantiationError.TooManyTypes)
}
