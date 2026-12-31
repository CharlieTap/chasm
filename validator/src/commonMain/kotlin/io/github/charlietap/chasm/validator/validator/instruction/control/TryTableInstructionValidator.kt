package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.BlockType
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.Label
import io.github.charlietap.chasm.validator.context.LabelKind
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.functionType
import io.github.charlietap.chasm.validator.ext.popValues
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.pushValues
import io.github.charlietap.chasm.validator.validator.type.BlockTypeValidator

internal fun TryTableInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.TryTable,
): Result<Unit, ModuleValidatorError> = TryTableInstructionValidator(
    context = context,
    instruction = instruction,
    blockTypeValidator = ::BlockTypeValidator,
    catchHandlerValidator = ::CatchHandlerValidator,
)

internal inline fun TryTableInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.TryTable,
    crossinline blockTypeValidator: ModuleValidator<BlockType>,
    crossinline catchHandlerValidator: ModuleValidator<ControlInstruction.CatchHandler>,
): Result<Unit, ModuleValidatorError> = binding {

    blockTypeValidator(context, instruction.blockType).bind()

    val functionType = context.functionType(instruction.blockType).bind()
    context.popValues(functionType.parameters).bind()

    instruction.handlers.forEach { handler ->
        catchHandlerValidator(context, handler).bind()
    }

    val exceptionHandler = Label(
        kind = LabelKind.TryTable,
        inputs = functionType.parameters,
        outputs = functionType.results,
        operandsDepth = context.operands.depth(),
        localChangesDepth = context.localChanges.size,
        unreachable = false,
    )

    context.labels.push(exceptionHandler)
    context.pushValues(functionType.parameters)
}
