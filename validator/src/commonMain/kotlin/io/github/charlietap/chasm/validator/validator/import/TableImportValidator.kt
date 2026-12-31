package io.github.charlietap.chasm.validator.validator.import

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.validator.type.TableTypeValidator
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun TableImportValidator(
    context: ModuleValidationContext,
    descriptor: Import.Descriptor.Table,
): Result<Unit, ModuleValidatorError> =
    TableImportValidator(
        context = context,
        descriptor = descriptor,
        typeValidator = ::TableTypeValidator,
        referenceTypeValidator = ::ValueTypeValidator,
    )

internal inline fun TableImportValidator(
    context: ModuleValidationContext,
    descriptor: Import.Descriptor.Table,
    crossinline typeValidator: ModuleValidator<CanonicalTableType>,
    crossinline referenceTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {
    typeValidator(context, descriptor.type).bind()
    referenceTypeValidator(context, descriptor.type.referenceType).bind()
}
