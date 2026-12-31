package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.arrayElement
import io.github.charlietap.chasm.validator.ext.arrayTypeId
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popI32

internal fun ArrayCopyInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.ArrayCopy,
): Result<Unit, ModuleValidatorError> = binding {

    val src = context.arrayTypeId(instruction.sourceTypeIndex).bind()
    val srcElement = context.arrayElement(src)

    val dst = context.arrayTypeId(instruction.destinationTypeIndex).bind()
    val dstElement = context.arrayElement(dst)

    if (!dstElement.isMutable || !context.matches(srcElement.storage, dstElement.storage)) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.popI32().bind()
    context.popI32().bind()
    context.pop(TypeWord.concrete(src, nullable = true)).bind()
    context.popI32().bind()
    context.pop(TypeWord.concrete(dst, nullable = true)).bind()
}
