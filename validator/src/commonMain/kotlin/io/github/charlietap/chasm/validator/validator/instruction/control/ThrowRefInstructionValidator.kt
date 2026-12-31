package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.unreachable

internal fun ThrowRefInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.ThrowRef,
): Result<Unit, ModuleValidatorError> = binding {
    context.pop(TypeWord.abstract(TypeCode.EXN, nullable = true)).bind()
    context.unreachable().bind()
}
