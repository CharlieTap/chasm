package io.github.charlietap.chasm.validator.context.scope

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Table
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.type.CanonicalResultType

internal fun TableScope(
    context: ModuleValidationContext,
    table: Table,
    block: (ModuleValidationContext) -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ModuleValidatorError> {
    val previousVisibleGlobalCount = context.visibleGlobalCount
    val previousResultType = context.expressionResultType
    context.visibleGlobalCount = context.importedGlobalCount
    context.expressionResultType = CanonicalResultType(table.type.referenceType)

    val result = block(context)
    context.visibleGlobalCount = previousVisibleGlobalCount
    context.expressionResultType = previousResultType
    return result
}
