package io.github.charlietap.chasm.validator.context.scope

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Global
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.type.CanonicalResultType

internal fun GlobalScope(
    context: ModuleValidationContext,
    global: Global,
    block: (ModuleValidationContext) -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ModuleValidatorError> {
    val previousVisibleGlobalCount = context.visibleGlobalCount
    val previousResultType = context.expressionResultType
    context.visibleGlobalCount = global.idx.idx.toInt()
    context.expressionResultType = CanonicalResultType(global.type.storage)

    val result = block(context)
    context.visibleGlobalCount = previousVisibleGlobalCount
    context.expressionResultType = previousResultType
    return result
}
