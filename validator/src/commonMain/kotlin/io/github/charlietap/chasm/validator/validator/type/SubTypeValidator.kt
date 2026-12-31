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

    val superType = types.superType(id)
    if (superType == Types.NO_SUPER_TYPE) {
        return Ok(Unit)
    }

    return if (types.isFinal(superType) || !types.matchesComposite(id, superType)) {
        Err(TypeValidatorError.TypeMismatch)
    } else {
        Ok(Unit)
    }
}
