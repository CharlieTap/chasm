package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.nonNull
import io.github.charlietap.chasm.validator.ext.popReference
import io.github.charlietap.chasm.validator.ext.push

internal fun RefAsNonNullInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefAsNonNull,
): Result<Unit, ModuleValidatorError> = binding {
    val referenceType = context.popReference().bind()
    context.push(referenceType.nonNull)
}
