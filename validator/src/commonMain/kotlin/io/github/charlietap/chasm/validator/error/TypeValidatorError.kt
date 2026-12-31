package io.github.charlietap.chasm.validator.error

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.type.table.Rejection

internal sealed interface TypeValidatorError : ModuleValidatorError {

    data object IncorrectLimits : TypeValidatorError

    data object TypeMismatch : TypeValidatorError

    data class UnknownType(val typeIndex: Index.TypeIndex) : TypeValidatorError

    data class InvalidType(
        val typeIndex: Int,
        val reason: Rejection,
    ) : TypeValidatorError
}
