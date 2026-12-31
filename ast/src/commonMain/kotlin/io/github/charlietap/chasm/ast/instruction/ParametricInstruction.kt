package io.github.charlietap.chasm.ast.instruction

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmInline

@InternalChasmApi
sealed interface ParametricInstruction : Instruction {
    data object Drop : ParametricInstruction

    data object Select : ParametricInstruction

    @JvmInline
    value class SelectWithType(val types: List<TypeWord>) : ParametricInstruction
}
