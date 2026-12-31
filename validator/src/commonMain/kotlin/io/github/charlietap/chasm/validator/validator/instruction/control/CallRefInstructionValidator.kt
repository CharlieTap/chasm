package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.functionType
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popValues
import io.github.charlietap.chasm.validator.ext.pushValues
import io.github.charlietap.chasm.validator.ext.typeId

internal fun CallRefInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.CallRef,
): Result<Unit, ModuleValidatorError> = binding {

    val id = context.typeId(instruction.typeIndex).bind()
    val functionType = context.functionType(instruction.typeIndex).bind()

    context.pop(TypeWord.concrete(id, nullable = true)).bind()
    context.popValues(functionType.parameters).bind()
    context.pushValues(functionType.results)
}
