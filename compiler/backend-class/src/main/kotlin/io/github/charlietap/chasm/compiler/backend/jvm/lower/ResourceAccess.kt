package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.klaas.LocalKind

internal fun LowerContext.pushResource(
    resource: Resource,
) {

    val binding = module.plan.binding
    val ordinal = binding.ordinal(resource)
    val field = boundFields.getOrPut(ordinal) { binding.field(resource) }
    val runtimeField = bindingFields.getOrPut(ordinal) { RuntimeField(module.bindingClasses[field.part], field.name, field.descriptor) }

    emit.load(LocalKind.Reference, Locals.BINDING)
    if (field.part != GeneratedClassNames.ROOT_BINDING_PART) {
        emit.getField(module.bindingParts[field.part])
    }
    emit.getField(runtimeField)
}

internal fun LowerContext.pushLongs(
    values: LongArray,
) {

    val field = constants.field(values)
    longsFields[field.name] = field

    emit.getStatic(field.field)
}

internal fun LowerContext.pushContext() = emit.load(LocalKind.Reference, Locals.CONTEXT)
