package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.validator.CoreTypeValidator
import io.github.charlietap.chasm.validator.context.TypeContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.validator.type.limits.LimitsValidator

internal fun TableTypeValidator(
    context: TypeContext,
    type: CanonicalTableType,
): Result<Unit, ModuleValidatorError> =
    TableTypeValidator(
        context = context,
        type = type,
        limitsValidator = ::LimitsValidator,
    )

internal inline fun TableTypeValidator(
    context: TypeContext,
    type: CanonicalTableType,
    crossinline limitsValidator: CoreTypeValidator<Limits>,
): Result<Unit, ModuleValidatorError> = binding {
    limitsValidator(context, type.limits).bind()
}
