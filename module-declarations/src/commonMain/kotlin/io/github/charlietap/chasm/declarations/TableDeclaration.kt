package io.github.charlietap.chasm.declarations

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.CanonicalTableType

@InternalChasmApi
data class TableDeclaration(
    val type: CanonicalTableType,
    val initExpression: ConstantExpression,
)
