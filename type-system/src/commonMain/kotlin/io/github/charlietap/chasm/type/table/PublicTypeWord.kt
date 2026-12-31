package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.PackedType

internal val AbstractHeapType.code: Int
    get() = when (this) {
        AbstractHeapType.Func -> TypeCode.FUNC
        AbstractHeapType.NoFunc -> TypeCode.NO_FUNC
        AbstractHeapType.Extern -> TypeCode.EXTERN
        AbstractHeapType.NoExtern -> TypeCode.NO_EXTERN
        AbstractHeapType.Exception -> TypeCode.EXN
        AbstractHeapType.NoException -> TypeCode.NO_EXN
        AbstractHeapType.Any -> TypeCode.ANY
        AbstractHeapType.Eq -> TypeCode.EQ
        AbstractHeapType.Struct -> TypeCode.STRUCT
        AbstractHeapType.Array -> TypeCode.ARRAY
        AbstractHeapType.I31 -> TypeCode.I31
        AbstractHeapType.None -> TypeCode.NONE
    }

internal val NumberType.code: Int
    get() = when (this) {
        NumberType.I32 -> TypeCode.I32
        NumberType.I64 -> TypeCode.I64
        NumberType.F32 -> TypeCode.F32
        NumberType.F64 -> TypeCode.F64
    }

internal val PackedType.code: Int
    get() = when (this) {
        PackedType.I8 -> TypeCode.I8
        PackedType.I16 -> TypeCode.I16
    }

internal fun abstractHeapType(code: Int): AbstractHeapType {
    return when (code) {
        TypeCode.FUNC -> AbstractHeapType.Func
        TypeCode.NO_FUNC -> AbstractHeapType.NoFunc
        TypeCode.EXTERN -> AbstractHeapType.Extern
        TypeCode.NO_EXTERN -> AbstractHeapType.NoExtern
        TypeCode.EXN -> AbstractHeapType.Exception
        TypeCode.NO_EXN -> AbstractHeapType.NoException
        TypeCode.ANY -> AbstractHeapType.Any
        TypeCode.EQ -> AbstractHeapType.Eq
        TypeCode.STRUCT -> AbstractHeapType.Struct
        TypeCode.ARRAY -> AbstractHeapType.Array
        TypeCode.I31 -> AbstractHeapType.I31
        TypeCode.NONE -> AbstractHeapType.None
        else -> error("no heap type has code $code")
    }
}

internal fun numberType(code: Int): NumberType {
    return when (code) {
        TypeCode.I32 -> NumberType.I32
        TypeCode.I64 -> NumberType.I64
        TypeCode.F32 -> NumberType.F32
        TypeCode.F64 -> NumberType.F64
        else -> error("no number type has code $code")
    }
}
