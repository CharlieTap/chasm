package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.hierarchyTop
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun RefCastInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefCast,
): Result<Unit, ModuleValidatorError> =
    RefCastInstructionValidator(
        context = context,
        instruction = instruction,
        referenceTypeValidator = ::ValueTypeValidator,
    )

internal inline fun RefCastInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefCast,
    crossinline referenceTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {

    referenceTypeValidator(context, instruction.referenceType).bind()

    val expected = context.hierarchyTop(instruction.referenceType).bind()
    context.pop(expected).bind()
    context.push(instruction.referenceType)
}
