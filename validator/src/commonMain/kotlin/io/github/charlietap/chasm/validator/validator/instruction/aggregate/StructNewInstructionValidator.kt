package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.structTypeId

internal fun StructNewInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.StructNew,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.structTypeId(instruction.typeIndex).bind()
    val types = context.types.table

    for (index in types.fieldCount(id) - 1 downTo 0) {
        context.pop(types.field(id, index).unpacked).bind()
    }

    context.push(TypeWord.concrete(id, nullable = false))
}
