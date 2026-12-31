package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.arrayElement
import io.github.charlietap.chasm.validator.ext.arrayTypeId
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.referenceType

internal fun ArrayNewElementInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.ArrayNewElement,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.arrayTypeId(instruction.typeIndex).bind()
    val element = context.arrayElement(id)

    val segment = context.referenceType(instruction.elementIndex).bind()
    if (!context.matches(segment, element.storage)) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    repeat(2) {
        context.popI32().bind()
    }
    context.push(TypeWord.concrete(id, nullable = false))
}
