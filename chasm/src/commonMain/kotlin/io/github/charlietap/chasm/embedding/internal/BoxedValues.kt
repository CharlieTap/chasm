package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue

internal class BoxedValues {

    fun word(value: NumberValue<*>): Long {
        return when (value) {
            is NumberValue.I32 -> value.value.toLong()
            is NumberValue.I64 -> value.value
            is NumberValue.F32 -> value.value.toRawBits().toLong()
            is NumberValue.F64 -> value.value.toRawBits()
        }
    }

    fun reference(value: ReferenceValue): Any? {
        return when (value) {
            is ReferenceValue.Null -> null
            is ReferenceValue.Struct -> value.reference
            is ReferenceValue.Array -> value.reference
            is ReferenceValue.I31 -> value.reference
            is ReferenceValue.Function -> value.reference
            is ReferenceValue.Exception -> value.reference
            is ReferenceValue.Extern -> value.value
        }
    }
}
