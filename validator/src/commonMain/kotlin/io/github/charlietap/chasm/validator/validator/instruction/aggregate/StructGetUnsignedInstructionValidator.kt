package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.structField
import io.github.charlietap.chasm.validator.ext.structTypeId

internal fun StructGetUnsignedInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.StructGetUnsigned,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.structTypeId(instruction.typeIndex).bind()
    val field = context.structField(id, instruction.fieldIndex).bind()

    if (!field.isPacked) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.pop(TypeWord.concrete(id, nullable = true)).bind()
    context.push(field.unpacked)
}
