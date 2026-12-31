package io.github.charlietap.chasm.validator.validator.instruction.control

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.InstructionValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.functionType
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.popTableAddress
import io.github.charlietap.chasm.validator.ext.popValues
import io.github.charlietap.chasm.validator.ext.pushValues
import io.github.charlietap.chasm.validator.ext.resultType
import io.github.charlietap.chasm.validator.ext.tableType
import io.github.charlietap.chasm.validator.ext.unreachable

internal fun ReturnCallIndirectInstructionValidator(
    context: ModuleValidationContext,
    instruction: ControlInstruction.ReturnCallIndirect,
): Result<Unit, ModuleValidatorError> = binding {

    val tableType = context.tableType(instruction.tableIndex).bind()
    if (!context.matches(TypeWord.abstract(TypeCode.FUNC, nullable = false), tableType.referenceType)) {
        Err(InstructionValidatorError.CallIndirectOnNonFunction).bind()
    }

    val functionType = context.functionType(instruction.typeIndex).bind()
    val resultType = context.resultType().bind()
    if (!context.matches(functionType.results, resultType)) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.popTableAddress(instruction.tableIndex).bind()
    context.popValues(functionType.parameters).bind()
    context.pushValues(functionType.results)
    context.popValues(resultType).bind()
    context.unreachable().bind()
}
