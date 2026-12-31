package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.popValues
import io.github.charlietap.chasm.validator.ext.resultType
import io.github.charlietap.chasm.validator.ext.unreachable

internal fun ReturnValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.Return,
): Result<Unit, ModuleValidatorError> = binding {
    val resultType = context.resultType().bind()
    context.popValues(resultType).bind()
    context.unreachable().bind()
}
