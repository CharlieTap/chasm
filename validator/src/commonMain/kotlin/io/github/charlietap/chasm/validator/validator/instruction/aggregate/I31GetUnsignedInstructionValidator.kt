package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.pushI32

internal fun I31GetUnsignedInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.I31GetUnsigned,
): Result<Unit, ModuleValidatorError> = binding {
    context.pop(TypeWord.abstract(TypeCode.I31, nullable = true)).bind()
    context.pushI32()
}
