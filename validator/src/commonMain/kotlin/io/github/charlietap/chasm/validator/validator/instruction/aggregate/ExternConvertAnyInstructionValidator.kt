package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.popReference
import io.github.charlietap.chasm.validator.ext.push

internal fun ExternConvertAnyInstructionValidator(
    context: ModuleValidationContext,
    instruction: AggregateInstruction.ExternConvertAny,
): Result<Unit, ModuleValidatorError> = binding {

    val actual = context.popReference().bind()
    if (!context.matches(actual, TypeWord.abstract(TypeCode.ANY, nullable = true))) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.push(TypeWord.abstract(TypeCode.EXTERN, nullable = actual.isNullable))
}
