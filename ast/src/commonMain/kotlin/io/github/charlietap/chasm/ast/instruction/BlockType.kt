package io.github.charlietap.chasm.ast.instruction

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmInline

@InternalChasmApi
sealed interface BlockType {
    data object Empty : BlockType

    @JvmInline
    value class ValType(val valueType: TypeWord) : BlockType

    @JvmInline
    value class SignedTypeIndex(val typeIndex: Int) : BlockType
}
