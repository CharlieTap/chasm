package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.runtime.compiled.gc.ArrayElement
import io.github.charlietap.chasm.runtime.compiled.gc.ArrayStorageLayout
import io.github.charlietap.chasm.runtime.compiled.gc.StorageLayout
import io.github.charlietap.chasm.runtime.compiled.gc.TypeDescription
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.InstanceTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal class CompiledTypeDescription(
    private val payload: CompiledModulePayload,
    private val instanceTypes: InstanceTypes,
    private val typeIndex: Int,
) : TypeDescription {

    override val key: String
        get() = payload.typeKeys.key(typeIndex)

    override val layout: StorageLayout?
        get() = when (payload.declared.types.moduleTypes.table.compositeKind(id())) {
            CompositeKind.Struct -> payload.structLayouts.layout(typeIndex, fields())
            CompositeKind.Array -> arrayLayout(fields().single())
            CompositeKind.Function -> null
        }

    private fun fields(): List<TypeWord> {

        val types = payload.declared.types.moduleTypes.table
        val id = id()

        return List(types.fieldCount(id)) { index -> instanceTypes.instantiate(types.field(id, index)) }
    }

    private fun arrayLayout(type: TypeWord): ArrayStorageLayout? {
        return arrayElement(type)?.let { element -> ArrayStorageLayout(type, element) }
    }

    private fun arrayElement(type: TypeWord): ArrayElement? {

        if (type.isReference) {
            return ArrayElement.REFERENCE
        }

        return when (type.storage.bits) {
            TypeCode.I8 -> ArrayElement.I8
            TypeCode.I16 -> ArrayElement.I16
            TypeCode.I32 -> ArrayElement.I32
            TypeCode.I64 -> ArrayElement.I64
            TypeCode.F32 -> ArrayElement.F32
            TypeCode.F64 -> ArrayElement.F64
            else -> null
        }
    }

    private fun id(): Int {
        return payload.declared.types.moduleTypes.id(typeIndex)
    }
}
