package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.branchValues
import io.github.charlietap.chasm.validator.ext.peek
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popAndReplaceValues

internal fun BreakOnNonNullInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.BrOnNonNull,
): Result<Unit, ModuleValidatorError> = binding {

    val label = context.labels.peek(instruction.labelIndex).bind()

    val outputs = label.branchValues
    if (outputs.size == 0) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    val last = outputs[outputs.size - 1]
    if (!last.isReference) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.pop(last.nullable()).bind()
    context.popAndReplaceValues(outputs, outputs.size - 1).bind()
}
