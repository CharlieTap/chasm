package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.InstructionValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.ext.typeId

internal fun RefFuncInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefFunc,
): Result<Unit, ModuleValidatorError> = binding {

    if (instruction.funcIdx !in context.refs) {
        Err(InstructionValidatorError.UnknownReference).bind<Unit>()
    }
    val id = context.typeId(instruction.funcIdx).bind()
    context.push(TypeWord.concrete(id, nullable = false))
}
