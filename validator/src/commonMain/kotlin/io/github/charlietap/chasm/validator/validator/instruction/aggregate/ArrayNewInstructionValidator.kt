package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.arrayElement
import io.github.charlietap.chasm.validator.ext.arrayTypeId
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.push

internal fun ArrayNewInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.ArrayNew,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.arrayTypeId(instruction.typeIndex).bind()
    val element = context.arrayElement(id)

    context.popI32().bind()
    context.pop(element.unpacked).bind()
    context.push(TypeWord.concrete(id, nullable = false))
}
