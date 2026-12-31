package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.functionType
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.peek
import io.github.charlietap.chasm.validator.ext.tagType

private val EXCEPTION = TypeWord.abstract(TypeCode.EXN, nullable = false)

internal fun CatchHandlerValidator(
    context: ModuleValidationContext,
    handler: ControlInstruction.CatchHandler,
): Result<Unit, ModuleValidatorError> = binding {

    val label = context.labels.peek(handler.labelIndex).bind()
    val outputs = label.outputs

    val valid = when (handler) {
        is ControlInstruction.CatchHandler.Catch -> {
            val tagType = context.tagType(handler.tagIndex).bind()
            val functionType = context.functionType(tagType.typeIndex).bind()
            functionType.results.size == 0 && context.matches(functionType.parameters, outputs)
        }
        is ControlInstruction.CatchHandler.CatchRef -> {
            val tagType = context.tagType(handler.tagIndex).bind()
            val functionType = context.functionType(tagType.typeIndex).bind()
            functionType.results.size == 0 && context.matches(functionType.parameters + EXCEPTION, outputs)
        }
        is ControlInstruction.CatchHandler.CatchAllRef -> outputs.size > 0 && context.matches(EXCEPTION, outputs[0])
        is ControlInstruction.CatchHandler.CatchAll -> outputs.size == 0
    }

    if (!valid) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }
}
