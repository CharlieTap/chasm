package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.Resource

internal fun LowerContext.loadObject(
    register: Int,
    resource: Resource,
) {
    val cached = if (cachesLoaded) analysis.cachedConstantSlot(resource) else null
    if (cached != null) {
        return emit.moveObject(register, registers.cachedConstant(cached))
    }
    loadBound(register, resource)
}

internal fun LowerContext.loadLongs(
    register: Int,
    values: LongArray,
) {
    emit.getStatic(register, constants.field(owner, values))
}

internal fun LowerContext.loadBoundInt(
    register: Int,
    resource: Resource,
) {
    loadBound(register, resource)
}

private fun LowerContext.loadBound(
    register: Int,
    resource: Resource,
) {

    val field = worker.bound(resource)

    emit.moveObject(register, registers.binding)
    if (field.part != GeneratedClassNames.ROOT_BINDING_PART) {
        emit.getField(register, register, worker.partField(field.part))
    }
    emit.getField(register, register, worker.boundField(field))
}
