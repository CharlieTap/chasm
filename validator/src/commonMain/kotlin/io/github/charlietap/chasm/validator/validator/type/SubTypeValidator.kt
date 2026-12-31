package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.type.table.Types
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError

internal fun SubTypeValidator(
    types: Types,
    id: Int,
): Result<Unit, ModuleValidatorError> {
    return if (types.extendsSuperType(id)) {
        Ok(Unit)
    } else {
        Err(TypeValidatorError.TypeMismatch)
    }
}
