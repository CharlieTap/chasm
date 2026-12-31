package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.branchValues
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.peek
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popAndReplaceValues
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.referenceDifference
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun BreakOnCastFailInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.BrOnCastFail,
): Result<Unit, ModuleValidatorError> =
    BreakOnCastFailInstructionValidator(
        context = context,
        instruction = instruction,
        referenceTypeValidator = ::ValueTypeValidator,
    )

internal inline fun BreakOnCastFailInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.BrOnCastFail,
    crossinline referenceTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {

    referenceTypeValidator(context, instruction.srcReferenceType).bind()
    referenceTypeValidator(context, instruction.dstReferenceType).bind()

    if (!context.matches(instruction.dstReferenceType, instruction.srcReferenceType)) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    val label = context.labels.peek(instruction.labelIndex).bind()
    val outputs = label.branchValues
    if (outputs.size == 0) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    val difference = referenceDifference(instruction.srcReferenceType, instruction.dstReferenceType)
    if (!context.matches(difference, outputs[outputs.size - 1])) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.pop(instruction.srcReferenceType).bind()
    context.popAndReplaceValues(outputs, outputs.size - 1).bind()
    context.push(instruction.dstReferenceType)
}
