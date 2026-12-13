package io.github.charlietap.chasm.embedding.compiled.internal

import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ValueType

internal class LaneValues {

    fun number(
        type: ValueType,
        value: ExecutionValue,
    ): Long {

        val numberType = requireNotNull((type as? ValueType.Number)?.numberType) { "$type is not a number type" }

        return when {
            numberType == NumberType.I32 && value is NumberValue.I32 -> value.value.toLong()
            numberType == NumberType.I64 && value is NumberValue.I64 -> value.value
            numberType == NumberType.F32 && value is NumberValue.F32 -> value.value.toRawBits().toLong()
            numberType == NumberType.F64 && value is NumberValue.F64 -> value.value.toRawBits()
            else -> throw IllegalArgumentException("$value is not a $numberType")
        }
    }

    fun reference(value: ExecutionValue): Any? {
        return when (value) {
            is ReferenceValue.Null -> null
            is ReferenceValue.Struct -> value.reference
            is ReferenceValue.Array -> value.reference
            is ReferenceValue.I31 -> value.reference
            is ReferenceValue.Function -> value.reference
            is ReferenceValue.Exception -> value.reference
            is ReferenceValue.Extern -> value.value
            else -> throw IllegalArgumentException("$value is not a reference")
        }
    }
}
