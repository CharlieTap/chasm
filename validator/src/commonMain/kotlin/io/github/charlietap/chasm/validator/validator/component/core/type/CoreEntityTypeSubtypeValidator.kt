package io.github.charlietap.chasm.validator.validator.component.core.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.type.component.CoreEntityType
import io.github.charlietap.chasm.type.component.CoreInstanceType
import io.github.charlietap.chasm.type.component.CoreModuleType
import io.github.charlietap.chasm.type.component.CoreType
import io.github.charlietap.chasm.validator.context.component.ComponentValidationContext
import io.github.charlietap.chasm.validator.error.ComponentValidatorError
import io.github.charlietap.chasm.validator.type.component.sortName

internal fun CoreEntityTypeSubtypeValidator(
    context: ComponentValidationContext,
    actual: CoreEntityType,
    expected: CoreEntityType,
): Result<Unit, ComponentValidatorError> = CoreEntityTypeSubtypeValidator(
    context = context,
    actual = actual,
    expected = expected,
    moduleTypeValidator = ::CoreModuleTypeSubtypeValidator,
    instanceTypeValidator = ::CoreInstanceTypeSubtypeValidator,
)

internal inline fun CoreEntityTypeSubtypeValidator(
    context: ComponentValidationContext,
    actual: CoreEntityType,
    expected: CoreEntityType,
    crossinline moduleTypeValidator: (
        ComponentValidationContext,
        CoreModuleType,
        CoreModuleType,
    ) -> Result<Unit, ComponentValidatorError>,
    crossinline instanceTypeValidator: (
        ComponentValidationContext,
        CoreInstanceType,
        CoreInstanceType,
    ) -> Result<Unit, ComponentValidatorError>,
): Result<Unit, ComponentValidatorError> {
    val matcher = context.coreTypeMatcher
    val matches = when {
        actual is CoreEntityType.Function && expected is CoreEntityType.Function ->
            matcher.function(actual.type, expected.type)

        actual is CoreEntityType.Table && expected is CoreEntityType.Table ->
            matcher.table(actual.type, expected.type)

        actual is CoreEntityType.Memory && expected is CoreEntityType.Memory ->
            matcher.memory(actual.type, expected.type)

        actual is CoreEntityType.Global && expected is CoreEntityType.Global ->
            matcher.global(actual.type, expected.type)

        actual is CoreEntityType.Tag && expected is CoreEntityType.Tag ->
            matcher.tag(actual.type, expected.type)

        actual is CoreEntityType.Type && expected is CoreEntityType.Type -> {
            val actualType = actual.type
            val expectedType = expected.type
            return when {
                actualType is CoreType.Defined && expectedType is CoreType.Defined -> {
                    if (matcher.function(actualType.type, expectedType.type)) {
                        Ok(Unit)
                    } else {
                        typeMismatch(actual, expected)
                    }
                }

                actualType is CoreType.Module && expectedType is CoreType.Module ->
                    moduleTypeValidator(context, actualType.type, expectedType.type)

                else -> typeMismatch(actual, expected)
            }
        }

        actual is CoreEntityType.Module && expected is CoreEntityType.Module ->
            return moduleTypeValidator(context, actual.type, expected.type)

        actual is CoreEntityType.Instance && expected is CoreEntityType.Instance ->
            return instanceTypeValidator(context, actual.type, expected.type)

        else -> false
    }

    return if (matches) Ok(Unit) else typeMismatch(actual, expected)
}

private fun typeMismatch(
    actual: CoreEntityType,
    expected: CoreEntityType,
): Result<Unit, ComponentValidatorError> = Err(
    ComponentValidatorError.TypeMismatch(
        expected = expected.sortName(),
        actual = actual.sortName(),
    ),
)
