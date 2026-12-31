package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.TypeContext
import io.github.charlietap.chasm.validator.error.FunctionValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError

internal fun ValueTypeValidator(
    @Suppress("UNUSED_PARAMETER") context: TypeContext,
    type: TypeWord,
): Result<Unit, ModuleValidatorError> {
    return if (type.isUnknown) {
        Err(FunctionValidatorError.UnknownType)
    } else {
        Ok(Unit)
    }
}
