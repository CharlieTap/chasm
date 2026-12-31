package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class CompositeKind(
    val top: Int,
    val bottom: Int,
) {
    Function(TypeWord.FUNC, TypeWord.NO_FUNC),
    Struct(TypeWord.STRUCT, TypeWord.NONE),
    Array(TypeWord.ARRAY, TypeWord.NONE),
}
