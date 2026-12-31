package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.isDefaultable
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.structTypeId

internal fun StructNewDefaultInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.StructNewDefault,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.structTypeId(instruction.typeIndex).bind()
    val types = context.types.table

    for (index in 0 until types.fieldCount(id)) {
        if (!types.field(id, index).isDefaultable) {
            Err(TypeValidatorError.TypeMismatch).bind<Unit>()
        }
    }

    context.push(TypeWord.concrete(id, nullable = false))
}
