package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun RefNullInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefNull,
): Result<Unit, ModuleValidatorError> =
    RefNullInstructionValidator(
        context = context,
        instruction = instruction,
        referenceTypeValidator = ::ValueTypeValidator,
    )

internal inline fun RefNullInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefNull,
    crossinline referenceTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {
    referenceTypeValidator(context, instruction.type).bind()
    context.push(instruction.type)
}
