package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
object TypeCode {
    const val BOTTOM = 0x01

    const val I32 = 0x7F
    const val I64 = 0x7E
    const val F32 = 0x7D
    const val F64 = 0x7C
    const val V128 = 0x7B
    const val I8 = 0x78
    const val I16 = 0x77

    const val NO_EXN = 0x74
    const val NO_FUNC = 0x73
    const val NO_EXTERN = 0x72
    const val NONE = 0x71
    const val FUNC = 0x70
    const val EXTERN = 0x6F
    const val ANY = 0x6E
    const val EQ = 0x6D
    const val I31 = 0x6C
    const val STRUCT = 0x6B
    const val ARRAY = 0x6A
    const val EXN = 0x69
}
