package io.github.charlietap.chasm.validator.validator.instruction.table

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.TableInstruction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.matches
import io.github.charlietap.chasm.validator.ext.popI32
import io.github.charlietap.chasm.validator.ext.popTableAddress
import io.github.charlietap.chasm.validator.ext.referenceType
import io.github.charlietap.chasm.validator.ext.tableType

internal fun TableInitInstructionValidator(
    context: ModuleValidationContext,
    instruction: TableInstruction.TableInit,
): Result<Unit, ModuleValidatorError> = binding {

    val tableType = context.tableType(instruction.tableIdx).bind()
    val elementSegmentReferenceType = context.referenceType(instruction.elemIdx).bind()

    if (!context.matches(elementSegmentReferenceType, tableType.referenceType)) {
        Err(TypeValidatorError.TypeMismatch).bind<Unit>()
    }

    context.popI32().bind()
    context.popI32().bind()
    context.popTableAddress(instruction.tableIdx).bind()
}
