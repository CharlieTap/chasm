package io.github.charlietap.chasm.embedding.shapes

import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.reference.ArrayReference
import io.github.charlietap.chasm.reference.ExceptionReference
import io.github.charlietap.chasm.reference.FunctionReference
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ValueType

internal fun writeArgument(
    type: ValueType,
    index: Int,
    value: ExecutionValue,
    words: LongArray,
    references: Array<Any?>,
) {
    when (type) {
        is ValueType.Number -> words[index] = word(type.numberType, index, value)
        is ValueType.Reference -> references[index] = reference(type, index, value)
        else -> throw IllegalArgumentException("parameter $index is $type, which cannot be passed from the host")
    }
}

internal fun readResult(
    type: ValueType,
    index: Int,
    words: LongArray,
    references: Array<Any?>,
): ExecutionValue {
    return when (type) {
        is ValueType.Number -> numberValue(type.numberType, words[index])
        is ValueType.Reference -> referenceValue(type.referenceType.heapType, references[index])
        else -> throw IllegalArgumentException("result $index is $type, which cannot be returned to the host")
    }
}

private fun word(
    type: NumberType,
    index: Int,
    value: ExecutionValue,
): Long {
    return when {
        type == NumberType.I32 && value is NumberValue.I32 -> value.value.toLong()
        type == NumberType.I64 && value is NumberValue.I64 -> value.value
        type == NumberType.F32 && value is NumberValue.F32 -> value.value.toRawBits().toLong()
        type == NumberType.F64 && value is NumberValue.F64 -> value.value.toRawBits()
        else -> throw IllegalArgumentException("argument $index is $value, but the parameter is $type")
    }
}

private fun reference(
    type: ValueType,
    index: Int,
    value: ExecutionValue,
): Any? {
    return when (value) {
        is ReferenceValue.Null -> null
        is ReferenceValue.Struct -> value.reference
        is ReferenceValue.Array -> value.reference
        is ReferenceValue.I31 -> value.reference
        is ReferenceValue.Function -> value.reference
        is ReferenceValue.Exception -> value.reference
        is ReferenceValue.Extern -> value.value
        else -> throw IllegalArgumentException("argument $index is $value, but the parameter is $type")
    }
}

private fun numberValue(
    type: NumberType,
    word: Long,
): ExecutionValue {
    return when (type) {
        NumberType.I32 -> NumberValue.I32(word.toInt())
        NumberType.I64 -> NumberValue.I64(word)
        NumberType.F32 -> NumberValue.F32(Float.fromBits(word.toInt()))
        NumberType.F64 -> NumberValue.F64(Double.fromBits(word))
    }
}

private fun referenceValue(
    heapType: HeapType,
    value: Any?,
): ReferenceValue {
    return when {
        value == null -> ReferenceValue.Null(bottom(heapType))
        heapType == AbstractHeapType.Extern || heapType == AbstractHeapType.NoExtern -> ReferenceValue.Extern(value)
        value is StructReference -> ReferenceValue.Struct(value)
        value is ArrayReference -> ReferenceValue.Array(value)
        value is I31Reference -> ReferenceValue.I31(value)
        value is FunctionReference -> ReferenceValue.Function(value)
        value is ExceptionReference -> ReferenceValue.Exception(value)
        else -> ReferenceValue.Extern(value)
    }
}

private fun bottom(heapType: HeapType): HeapType {

    val definesFunction = heapType is ConcreteHeapType.Defined &&
        heapType.definedType.recursiveType.subTypes[heapType.definedType.recursiveTypeIndex].compositeType is CompositeType.Function

    return when {
        heapType == AbstractHeapType.Func || heapType == AbstractHeapType.NoFunc || definesFunction -> AbstractHeapType.NoFunc
        heapType == AbstractHeapType.Extern || heapType == AbstractHeapType.NoExtern -> AbstractHeapType.NoExtern
        heapType == AbstractHeapType.Exception || heapType == AbstractHeapType.NoException -> AbstractHeapType.NoException
        else -> AbstractHeapType.None
    }
}
