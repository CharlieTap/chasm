package io.github.charlietap.chasm.declarations

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
data class GlobalDeclaration(
    val type: TypeWord,
    val initExpression: ConstantExpression,
)
