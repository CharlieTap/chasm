package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TagValidatorError
import io.github.charlietap.chasm.validator.ext.functionType

internal fun TagTypeValidator(
    context: ModuleValidationContext,
    type: ModuleTagType,
): Result<Unit, ModuleValidatorError> = binding {
    val functionType = context.functionType(type.typeIndex).bind()
    if (functionType.outputs.size > 0) {
        Err(TagValidatorError.InvalidTagType).bind()
    }
}
