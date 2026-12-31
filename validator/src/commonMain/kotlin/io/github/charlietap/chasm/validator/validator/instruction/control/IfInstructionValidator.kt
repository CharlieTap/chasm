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
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.popValues
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.pushValues
import io.github.charlietap.chasm.validator.validator.type.BlockTypeValidator

internal fun IfInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.If,
): Result<Unit, ModuleValidatorError> =
    IfInstructionValidator(
        context = context,
        instruction = instruction,
        blockTypeValidator = ::BlockTypeValidator,
    )

internal inline fun IfInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.If,
    crossinline blockTypeValidator: ModuleValidator<BlockType>,
): Result<Unit, ModuleValidatorError> = binding {

    blockTypeValidator(context, instruction.blockType).bind()

    val functionType = context.functionType(instruction.blockType).bind()

    context.popI32().bind()
    context.popValues(functionType.parameters).bind()

    val label = Label(
        kind = LabelKind.IfThen,
        inputs = functionType.parameters,
        outputs = functionType.results,
        operandsDepth = context.operands.depth(),
        localChangesDepth = context.localChanges.size,
        unreachable = false,
    )

    context.labels.push(label)
    context.pushValues(functionType.parameters)
}
