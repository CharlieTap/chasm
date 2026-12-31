package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.PackedType

internal val AbstractHeapType.code: Int
    get() = when (this) {
        AbstractHeapType.Func -> TypeWord.FUNC
        AbstractHeapType.NoFunc -> TypeWord.NO_FUNC
        AbstractHeapType.Extern -> TypeWord.EXTERN
        AbstractHeapType.NoExtern -> TypeWord.NO_EXTERN
        AbstractHeapType.Exception -> TypeWord.EXN
        AbstractHeapType.NoException -> TypeWord.NO_EXN
        AbstractHeapType.Any -> TypeWord.ANY
        AbstractHeapType.Eq -> TypeWord.EQ
        AbstractHeapType.Struct -> TypeWord.STRUCT
        AbstractHeapType.Array -> TypeWord.ARRAY
        AbstractHeapType.I31 -> TypeWord.I31
        AbstractHeapType.None -> TypeWord.NONE
    }

internal val NumberType.code: Int
    get() = when (this) {
        NumberType.I32 -> TypeWord.I32
        NumberType.I64 -> TypeWord.I64
        NumberType.F32 -> TypeWord.F32
        NumberType.F64 -> TypeWord.F64
    }

internal val PackedType.code: Int
    get() = when (this) {
        PackedType.I8 -> TypeWord.I8
        PackedType.I16 -> TypeWord.I16
    }

internal fun abstractHeapType(code: Int): AbstractHeapType {
    return when (code) {
        TypeWord.FUNC -> AbstractHeapType.Func
        TypeWord.NO_FUNC -> AbstractHeapType.NoFunc
        TypeWord.EXTERN -> AbstractHeapType.Extern
        TypeWord.NO_EXTERN -> AbstractHeapType.NoExtern
        TypeWord.EXN -> AbstractHeapType.Exception
        TypeWord.NO_EXN -> AbstractHeapType.NoException
        TypeWord.ANY -> AbstractHeapType.Any
        TypeWord.EQ -> AbstractHeapType.Eq
        TypeWord.STRUCT -> AbstractHeapType.Struct
        TypeWord.ARRAY -> AbstractHeapType.Array
        TypeWord.I31 -> AbstractHeapType.I31
        TypeWord.NONE -> AbstractHeapType.None
        else -> error("no heap type has code $code")
    }
}

internal fun numberType(code: Int): NumberType {
    return when (code) {
        TypeWord.I32 -> NumberType.I32
        TypeWord.I64 -> NumberType.I64
        TypeWord.F32 -> NumberType.F32
        TypeWord.F64 -> NumberType.F64
        else -> error("no number type has code $code")
    }
}
