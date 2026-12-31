package io.github.charlietap.chasm.validator.context.scope

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.ElementSegment
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.tableType
import io.github.charlietap.chasm.validator.ext.word
import io.github.charlietap.chasm.validator.type.CanonicalResultType

internal fun ActiveElementSegmentModeScope(
    context: ModuleValidationContext,
    mode: ElementSegment.Mode.Active,
    block: (ModuleValidationContext) -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ModuleValidatorError> {
    val tableType = context.tableType(mode.tableIndex).getOrElse { error ->
        return Err(error)
    }
    val previousResultType = context.expressionResultType
    context.expressionResultType = CanonicalResultType(tableType.addressType.word)

    val result = block(context)
    context.expressionResultType = previousResultType
    return result
}
