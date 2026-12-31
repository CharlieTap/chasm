package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.BlockType
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.FunctionValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError

internal fun BlockTypeValidator(
    context: ModuleValidationContext,
    type: BlockType,
): Result<Unit, ModuleValidatorError> =
    BlockTypeValidator(
        context = context,
        type = type,
        valueTypeValidator = ::ValueTypeValidator,
    )

internal inline fun BlockTypeValidator(
    context: ModuleValidationContext,
    type: BlockType,
    crossinline valueTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {
    when (type) {
        BlockType.Empty -> Unit
        is BlockType.SignedTypeIndex -> {
            if (type.typeIndex !in 0 until context.types.count) {
                Err(FunctionValidatorError.UnknownType).bind()
            }
        }
        is BlockType.ValType -> valueTypeValidator(context, type.valueType).bind()
    }
}
