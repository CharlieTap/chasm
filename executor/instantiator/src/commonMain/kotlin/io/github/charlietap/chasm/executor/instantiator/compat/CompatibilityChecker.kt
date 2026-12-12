package io.github.charlietap.chasm.executor.instantiator.compat

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.SharedStatus

internal typealias CompatibilityChecker = (ModuleDeclarations) -> Result<Unit, ModuleTrapError>

internal fun CompatibilityChecker(
    module: ModuleDeclarations,
): Result<Unit, ModuleTrapError> = binding {

    val importedAddresses = module.imports.mapNotNull { import ->
        when (val descriptor = import.descriptor) {
            is Import.Descriptor.Memory -> descriptor.type.addressType
            is Import.Descriptor.Table -> descriptor.type.addressType
            else -> null
        }
    }
    val memoryAddresses = module.memories.map { memory -> memory.addressType }
    val tableAddresses = module.tables.map { table -> table.type.addressType }
    val addresses = importedAddresses + memoryAddresses + tableAddresses
    if (addresses.any { it == AddressType.I64 }) {
        Err(InstantiationError.UnsupportedMemory64Module).bind()
    }

    if (module.memories.any { it.shared == SharedStatus.Shared }) {
        Err(InstantiationError.UnsupportedThreadsModule).bind()
    }
}
