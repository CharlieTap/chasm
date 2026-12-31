package io.github.charlietap.chasm.ast.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.Index.TableIndex
import io.github.charlietap.chasm.type.table.CanonicalTableType

@InternalChasmApi
data class Table(
    val idx: TableIndex,
    val type: CanonicalTableType,
    val initExpression: Expression,
)
