package io.github.charlietap.chasm.validator.context.scope

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.Function
import io.github.charlietap.chasm.validator.context.Label
import io.github.charlietap.chasm.validator.context.LabelKind
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.functionType
import io.github.charlietap.chasm.validator.ext.isDefaultable
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.type.InitializationStatus
import io.github.charlietap.chasm.validator.type.LocalType

internal fun FunctionScope(
    context: ModuleValidationContext,
    function: Function,
    block: (ModuleValidationContext) -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ModuleValidatorError> {

    val functionType = context.functionType(function.typeIndex).getOrElse { error ->
        return Err(error)
    }
    val label = Label(
        kind = LabelKind.Function,
        inputs = functionType.parameters,
        outputs = functionType.results,
        operandsDepth = context.operands.depth(),
        localChangesDepth = context.localChanges.size,
        unreachable = false,
    )

    for (index in 0 until functionType.parameters.size) {
        context.locals += LocalType(InitializationStatus.SET, functionType.parameters[index])
    }
    function.locals.forEach { local ->
        val status = if (local.type.isDefaultable) InitializationStatus.SET else InitializationStatus.UNSET
        context.locals += LocalType(status, local.type)
    }

    val resultType = context.functionContext.result

    context.functionContext.labels.push(label)
    context.functionContext.result = functionType.results

    return try {
        block(context)
    } finally {
        context.functionContext.labels.clear()
        context.functionContext.locals.clear()
        context.functionContext.localChanges.clear()
        context.functionContext.operands.clear()
        context.functionContext.result = resultType
    }
}
