package io.github.charlietap.chasm.compiler.backend.dex.abi

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.returnDescriptor
import io.github.charlietap.chasm.compiler.backend.abi.staticParameters
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.runtime.compiled.CHUNK_METHOD_SEPARATOR
import io.github.charlietap.chasm.runtime.compiled.FUNCTION_METHOD_PREFIX
import io.github.charlietap.chasm.runtime.compiled.TRAP_DIAGNOSTICS_SOURCE_FILE
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.DexField

internal fun entryClass(
    entryPath: String,
    index: Int,
): String {
    return "L$entryPath\$Entry$index;"
}

internal fun bindingField(
    names: GeneratedClassNames,
    field: BoundField,
): DexField {
    return DexField(ClassType(names.binding(field.part)), field.name, valueType(field.descriptor))
}

internal fun bindingPartField(
    names: GeneratedClassNames,
    part: Int,
): DexField {
    return DexField(ClassType(names.rootBinding()), "$BINDING_PART$part", ClassType(names.binding(part)))
}

private const val BINDING_PART = "part"

internal fun installEntriesClass(
    entryPath: String,
    group: Int,
): String {
    return "L$entryPath\$InstallEntries$group;"
}

internal fun functionName(
    index: Int,
) = "$FUNCTION_METHOD_PREFIX$index"

internal fun functionMethod(
    owner: String,
    binding: String,
    index: Int,
    type: CanonicalFunctionType,
    reference: String,
) =
    MethodRef(owner, functionName(index), staticParameters(type, binding, reference), returnDescriptor(type, reference))

internal const val SOURCE_FILE = TRAP_DIAGNOSTICS_SOURCE_FILE

internal fun chunkName(
    function: String,
    chunk: Int,
) = "$function$CHUNK_METHOD_SEPARATOR$chunk"
