package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.PLATFORM_METHODS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_CLASSES
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_CONSTRUCTORS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_FIELDS
import io.github.charlietap.chasm.compiler.backend.abi.RUNTIME_METHODS
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeCatalogue
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.platformFills
import io.github.charlietap.chasm.compiler.backend.analysis.form.MemoryOperation
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_PACKAGE

@InternalChasmApi
fun runtimeCatalogue(): RuntimeCatalogue {

    val methods = RUNTIME_METHODS + memoryAccessMethods()
    val owners = methods.map(MethodRef::owner) + RUNTIME_FIELDS.map(RuntimeField::owner) + RUNTIME_CONSTRUCTORS.map(MethodRef::owner)

    return RuntimeCatalogue(
        classes = (RUNTIME_CLASSES + owners).distinct(),
        methods = methods,
        fields = RUNTIME_FIELDS,
        constructors = RUNTIME_CONSTRUCTORS,
        platformMethods = PLATFORM_METHODS + platformFills(),
        fullyExposedPackages = listOf("L$STORAGE_PACKAGE"),
    )
}

internal fun memoryAccessMethods(): List<MethodRef> {
    return MemoryOperation.entries.map(MemoryOperation::helperMethod)
}
