package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingPartField
import org.objectweb.asm.Opcodes

internal fun LowerContext.pushResource(
    resource: Resource,
) {

    val binding = module.plan.binding
    val field = boundFields.getOrPut(binding.ordinal(resource)) { binding.field(resource) }

    emit.load(Opcodes.ALOAD, Locals.BINDING)
    if (field.part != GeneratedClassNames.ROOT_BINDING_PART) {
        emit.getField(module.bindingType, bindingPartField(field.part), module.names.binding(field.part))
    }
    emit.getField(module.names.binding(field.part), field.name, field.descriptor)
}

internal fun LowerContext.pushLongs(
    values: LongArray,
) {

    val field = facts.constants.field(values)
    longsFields[field.name] = field

    emit.getStatic(owner, field.name, LONGS_DESCRIPTOR)
}

private const val LONGS_DESCRIPTOR = "[J"

internal fun LowerContext.pushContext() = emit.load(Opcodes.ALOAD, Locals.CONTEXT)
