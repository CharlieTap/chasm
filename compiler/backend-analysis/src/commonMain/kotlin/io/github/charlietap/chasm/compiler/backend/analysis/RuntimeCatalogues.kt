package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.FULLY_EXPOSED_CLASSES
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.PLATFORM_METHODS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_CLASSES
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_CONSTRUCTORS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_FIELDS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_METHODS
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeCatalogue
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.memoryAccess
import io.github.charlietap.chasm.compiler.backend.abi.platformFills
import io.github.charlietap.chasm.compiler.backend.analysis.form.MemoryOperation
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_PACKAGE
import io.github.charlietap.chasm.type.NumberType

@InternalChasmApi
fun runtimeCatalogue(): RuntimeCatalogue {

    val methods = RUNTIME_METHODS + memoryAccessMethods()
    val owners = methods.map(MethodRef::owner) + RUNTIME_FIELDS.map(RuntimeField::owner) + RUNTIME_CONSTRUCTORS.map(MethodRef::owner)

    return RuntimeCatalogue(
        classes = (RUNTIME_CLASSES + owners + FULLY_EXPOSED_CLASSES).distinct(),
        methods = methods,
        fields = RUNTIME_FIELDS,
        constructors = RUNTIME_CONSTRUCTORS,
        platformMethods = PLATFORM_METHODS + platformFills(),
        fullyExposedClasses = FULLY_EXPOSED_CLASSES,
        fullyExposedPackages = listOf("L$STORAGE_PACKAGE"),
    )
}

internal fun memoryAccessMethods(): List<MethodRef> {
    return MemoryOperation.entries.map { operation ->
        val type = numberDescriptor(operation.type)
        if (operation.isStore) {
            memoryAccess(operation.helperName, value = type, result = null)
        } else {
            memoryAccess(operation.helperName, value = null, result = type)
        }
    }
}

private fun numberDescriptor(type: NumberType): String {
    return when (type) {
        NumberType.I32 -> "I"
        NumberType.I64 -> "J"
        NumberType.F32 -> "F"
        NumberType.F64 -> "D"
    }
}
