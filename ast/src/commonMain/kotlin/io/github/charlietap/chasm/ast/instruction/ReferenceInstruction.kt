package io.github.charlietap.chasm.ast.instruction

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmInline

@InternalChasmApi
sealed interface ReferenceInstruction : Instruction {
    @JvmInline
    value class RefNull(val type: TypeWord) : ReferenceInstruction

    data object RefIsNull : ReferenceInstruction

    data object RefAsNonNull : ReferenceInstruction

    @JvmInline
    value class RefFunc(val funcIdx: Index.FunctionIndex) : ReferenceInstruction

    data object RefEq : ReferenceInstruction

    @JvmInline
    value class RefTest(val referenceType: TypeWord) : ReferenceInstruction

    @JvmInline
    value class RefCast(val referenceType: TypeWord) : ReferenceInstruction
}
