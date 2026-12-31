package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.push

internal fun RefI31InstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.RefI31,
): Result<Unit, ModuleValidatorError> = binding {
    context.popI32().bind()
    context.push(TypeWord.abstract(TypeCode.I31, nullable = false))
}
