package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class CompositeKind(
    val top: Int,
    val bottom: Int,
) {
    Function(TypeCode.FUNC, TypeCode.NO_FUNC),
    Struct(TypeCode.STRUCT, TypeCode.NONE),
    Array(TypeCode.ARRAY, TypeCode.NONE),
}
