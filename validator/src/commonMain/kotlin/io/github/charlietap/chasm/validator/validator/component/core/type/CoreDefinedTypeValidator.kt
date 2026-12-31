package io.github.charlietap.chasm.validator.validator.component.core.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import com.github.michaelbull.result.mapError
import io.github.charlietap.chasm.ast.component.CoreTypeDefinition
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.component.CoreType
import io.github.charlietap.chasm.type.table.Types
import io.github.charlietap.chasm.validator.context.component.ComponentValidationContext
import io.github.charlietap.chasm.validator.error.ComponentValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.validator.type.SubTypeValidator

internal fun CoreDefinedTypeValidator(
    context: ComponentValidationContext,
    definition: CoreTypeDefinition.DefinedType,
): Result<Unit, ComponentValidatorError> = CoreDefinedTypeValidator(
    context = context,
    definition = definition,
    subTypeValidator = ::SubTypeValidator,
)

internal inline fun CoreDefinedTypeValidator(
    context: ComponentValidationContext,
    definition: CoreTypeDefinition.DefinedType,
    crossinline subTypeValidator: (Types, Int) -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ComponentValidatorError> = binding {

    val coreTypes = context.frame.coreTypes
    val first = when (definition) {
        is CoreTypeDefinition.DefinedType.Canonical -> definition.id
        is CoreTypeDefinition.DefinedType.Rejected -> {
            val error = TypeValidatorError.InvalidType(coreTypes.size, definition.reason)
            Err(ComponentValidatorError.EmbeddedModule(error)).bind()
        }
        CoreTypeDefinition.DefinedType.Empty -> Err(ComponentValidatorError.InvalidType(EMPTY_RECURSIVE_TYPE)).bind()
    }

    val ids = first until first + context.coreTypes.subTypeCount(first)
    for (id in ids) {
        subTypeValidator(context.coreTypes, id)
            .mapError(ComponentValidatorError::EmbeddedModule)
            .bind()
    }

    ids.mapTo(coreTypes) { id -> CoreType.Defined(context.publicCoreTypes.definedType(id)) }
}

private const val EMPTY_RECURSIVE_TYPE = "core recursive type must define at least one subtype"
