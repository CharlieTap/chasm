package io.github.charlietap.chasm.validator.validator.instruction.table

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.TableInstruction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.popTableAddress
import io.github.charlietap.chasm.validator.ext.pushTableAddress
import io.github.charlietap.chasm.validator.ext.tableType

internal fun TableGrowInstructionValidator(
    context: ModuleValidationContext,
    instruction: TableInstruction.TableGrow,
): Result<Unit, ModuleValidatorError> = binding {

    val tableType = context.tableType(instruction.tableIdx).bind()

    context.popTableAddress(instruction.tableIdx).bind()
    context.pop(tableType.referenceType).bind()

    context.pushTableAddress(instruction.tableIdx).bind()
}
