package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError

internal fun TypesValidator(context: ModuleValidationContext): Result<Unit, ModuleValidatorError> {
    return TypesValidator(
        context = context,
        subTypeValidator = ::SubTypeValidator,
        valueTypeValidator = ::ValueTypeValidator,
    )
}

internal inline fun TypesValidator(
    context: ModuleValidationContext,
    crossinline subTypeValidator: (Types, Int) -> Result<Unit, ModuleValidatorError>,
    crossinline valueTypeValidator: ModuleValidator<TypeWord>,
): Result<Unit, ModuleValidatorError> = binding {

    context.types.invalid?.let { invalid ->
        Err(TypeValidatorError.InvalidType(invalid.typeIndex, invalid.reason)).bind<Unit>()
    }

    val types = context.types
    for (typeIndex in 0 until types.count) {
        subTypeValidator(types.table, types.id(typeIndex)).bind()
    }

    context.globals.forEach { type ->
        valueTypeValidator(context, type).bind()
    }
    context.tables.forEach { type ->
        valueTypeValidator(context, type.referenceType).bind()
    }
    context.elems.forEach { type ->
        valueTypeValidator(context, type).bind()
    }
}
