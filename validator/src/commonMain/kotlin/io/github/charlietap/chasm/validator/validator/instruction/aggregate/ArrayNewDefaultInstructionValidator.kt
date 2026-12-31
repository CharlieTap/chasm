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
import io.github.charlietap.chasm.validator.ext.isDefaultable
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.push

internal fun ArrayNewDefaultInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.ArrayNewDefault,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.arrayTypeId(instruction.typeIndex).bind()

    if (!context.arrayElement(id).isDefaultable) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.popI32().bind()
    context.push(TypeWord.concrete(id, nullable = false))
}
