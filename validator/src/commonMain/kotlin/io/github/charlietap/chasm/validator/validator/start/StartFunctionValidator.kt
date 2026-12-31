package io.github.charlietap.chasm.validator.validator.start

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.StartFunction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.StartFunctionValidatorError
import io.github.charlietap.chasm.validator.ext.functionType

internal fun StartFunctionValidator(
    context: ModuleValidationContext,
    startFunction: StartFunction,
): Result<Unit, ModuleValidatorError> = binding {

    val type = context.functionType(startFunction.idx).bind()

    if (type.inputs.size > 0 || type.outputs.size > 0) {
        Err(StartFunctionValidatorError.InvalidStartFunction).bind<Unit>()
    }
}
