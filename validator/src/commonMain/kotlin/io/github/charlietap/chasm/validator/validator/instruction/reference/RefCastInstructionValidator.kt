package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import com.github.michaelbull.result.toResultOr
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.extremas.TopOf
import io.github.charlietap.chasm.type.extremas.TopOfHeapType
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.ext.pop
import io.github.charlietap.chasm.validator.ext.push
import io.github.charlietap.chasm.validator.validator.type.ReferenceTypeValidator

internal fun RefCastInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefCast,
): Result<Unit, ModuleValidatorError> =
    RefCastInstructionValidator(
        context = context,
        instruction = instruction,
        referenceTypeValidator = ::ReferenceTypeValidator,
        topOfHeapType = ::TopOfHeapType,
    )

internal inline fun RefCastInstructionValidator(
    context: ModuleValidationContext,
    instruction: ReferenceInstruction.RefCast,
    crossinline referenceTypeValidator: ModuleValidator<ReferenceType>,
    crossinline topOfHeapType: TopOf<HeapType>,
): Result<Unit, ModuleValidatorError> = binding {

    referenceTypeValidator(context, instruction.referenceType).bind()

    val superType = topOfHeapType(instruction.referenceType.heapType, context.types)
        .toResultOr {
            TypeValidatorError.TypeMismatch
        }.bind()

    val expected = ValueType.Reference(ReferenceType.RefNull(superType))
    context.pop(expected).bind()

    context.push(ValueType.Reference(instruction.referenceType))
}
