package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.embedding.value.VectorValue
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal fun matchesType(
    type: ValueType,
    value: ExecutionValue,
): Boolean {
    return when (type) {
        is ValueType.Number -> when (type.numberType) {
            NumberType.I32 -> value is NumberValue.I32
            NumberType.I64 -> value is NumberValue.I64
            NumberType.F32 -> value is NumberValue.F32
            NumberType.F64 -> value is NumberValue.F64
        }
        is ValueType.Vector -> value is VectorValue.V128
        is ValueType.Reference -> {
            value is ReferenceValue && (type.referenceType is ReferenceType.RefNull || value !is ReferenceValue.Null)
        }
    }
}

internal fun packedValue(
    field: TypeWord,
    value: Long,
): Long {
    return when (field.storage.bits) {
        TypeCode.I8 -> value and BYTE_MASK
        TypeCode.I16 -> value and SHORT_MASK
        else -> value
    }
}

private const val BYTE_MASK = 0xFFL
private const val SHORT_MASK = 0xFFFFL
