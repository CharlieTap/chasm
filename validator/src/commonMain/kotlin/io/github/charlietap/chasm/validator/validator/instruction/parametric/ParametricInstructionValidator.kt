package io.github.charlietap.chasm.validator.validator.instruction.parametric

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ParametricInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun ParametricInstructionValidator(
    context: ModuleValidationContext,
    instruction: ParametricInstruction,
): Result<Unit, ModuleValidatorError> =
    ParametricInstructionValidator(
        context = context,
        instruction = instruction,
        valueTypeValidator = ::ValueTypeValidator,
    )

internal inline fun ParametricInstructionValidator(
    context: ModuleValidationContext,
    instruction: ParametricInstruction,
    crossinline valueTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {
    when (instruction) {
        ParametricInstruction.Drop -> {
            context.pop().bind()
        }
        ParametricInstruction.Select -> {

            context.popI32().bind()

            val second = context.pop().bind()
            val first = context.pop().bind()
            if (second.isReference || first.isReference) {
                Err(TypeValidatorError.TypeMismatch).bind<Unit>()
            }

            val known = first != TypeWord.Bottom && second != TypeWord.Bottom
            if (known && first != second) {
                Err(TypeValidatorError.TypeMismatch).bind<Unit>()
            }

            context.push(if (first == TypeWord.Bottom) second else first)
        }

        is ParametricInstruction.SelectWithType -> {

            instruction.types.forEach { type ->
                valueTypeValidator(context, type).bind()
            }

            context.popI32().bind()

            if (instruction.types.size != 1) {
                Err(TypeValidatorError.TypeMismatch).bind<Unit>()
            }

            val expected = instruction.types.first()
            repeat(2) {
                context.pop(expected).bind()
            }

            context.push(expected)
        }
    }
}
