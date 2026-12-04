package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
object ProgramOpcode {
    const val I32_CONST = 0
    const val I64_CONST = 1
    const val F32_CONST = 2
    const val F64_CONST = 3
    const val V128_CONST_LOW = 4
    const val V128_CONST_HIGH = 5
    const val I32_ADD = 6
    const val I32_SUB = 7
    const val I32_MUL = 8
    const val I64_ADD = 9
    const val I64_SUB = 10
    const val I64_MUL = 11
    const val GLOBAL_GET = 12
    const val REF_NULL = 13
    const val REF_FUNC = 14
    const val STRUCT_NEW = 15
    const val STRUCT_NEW_DEFAULT = 16
    const val ARRAY_NEW = 17
    const val ARRAY_NEW_DEFAULT = 18
    const val ARRAY_NEW_FIXED = 19
    const val REF_I31 = 20
    const val ANY_CONVERT_EXTERN = 21
    const val EXTERN_CONVERT_ANY = 22
}
