package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.pushI32

internal fun RefEqInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefEq,
): Result<Unit, ModuleValidatorError> = binding {

    val eqRef = TypeWord.abstract(TypeCode.EQ, nullable = true)

    context.pop(eqRef).bind()
    context.pop(eqRef).bind()

    context.pushI32()
}
