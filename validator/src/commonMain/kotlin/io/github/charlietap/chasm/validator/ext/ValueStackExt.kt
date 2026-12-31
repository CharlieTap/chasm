package io.github.charlietap.chasm.validator.ext

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.andThen
import com.github.michaelbull.result.map
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.Label
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidationException
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.error.getOrThrowValidation

private fun ModuleValidationContext.popOrAbsent(): TypeWord {

    val label = labels.peekOrNull() ?: Label.DEFAULT

    return when {
        operands.depth() > label.operandsDepth -> operands.pop()
        label.unreachable -> TypeWord.Bottom
        else -> TypeWord.Absent
    }
}

internal fun ModuleValidationContext.pop(): Result<TypeWord, ModuleValidatorError> {
    val actual = popOrAbsent()
    return if (actual == TypeWord.Absent) {
        Err(TypeValidatorError.TypeMismatch)
    } else {
        Ok(actual)
    }
}

internal fun ModuleValidationContext.pop(expected: TypeWord): Result<Unit, ModuleValidatorError> {
    return if (matches(popOrAbsent(), expected)) {
        Ok(Unit)
    } else {
        Err(TypeValidatorError.TypeMismatch)
    }
}

internal fun ModuleValidationContext.popOrThrow(expected: TypeWord) {
    if (!matches(popOrAbsent(), expected)) {
        throw ModuleValidationException(TypeValidatorError.TypeMismatch)
    }
}

internal fun ModuleValidationContext.push(word: TypeWord) {
    operands.push(word)
}

internal fun ModuleValidationContext.popReference(): Result<TypeWord, ModuleValidatorError> {

    val actual = popOrAbsent()

    return when {
        actual.isReference -> Ok(actual)
        actual == TypeWord.Bottom -> Ok(TypeWord.abstract(TypeCode.BOTTOM, nullable = false))
        else -> Err(TypeValidatorError.TypeMismatch)
    }
}

internal fun ModuleValidationContext.popI32(): Result<Unit, ModuleValidatorError> = pop(TypeWord.I32)

internal fun ModuleValidationContext.popI64(): Result<Unit, ModuleValidatorError> = pop(TypeWord.I64)

internal fun ModuleValidationContext.popF32(): Result<Unit, ModuleValidatorError> = pop(TypeWord.F32)

internal fun ModuleValidationContext.popF64(): Result<Unit, ModuleValidatorError> = pop(TypeWord.F64)

internal fun ModuleValidationContext.popI32OrThrow() = popOrThrow(TypeWord.I32)

internal fun ModuleValidationContext.popI64OrThrow() = popOrThrow(TypeWord.I64)

internal fun ModuleValidationContext.popF32OrThrow() = popOrThrow(TypeWord.F32)

internal fun ModuleValidationContext.popF64OrThrow() = popOrThrow(TypeWord.F64)

internal fun ModuleValidationContext.pushI32() = operands.push(TypeWord.I32)

internal fun ModuleValidationContext.pushI64() = operands.push(TypeWord.I64)

internal fun ModuleValidationContext.pushF32() = operands.push(TypeWord.F32)

internal fun ModuleValidationContext.pushF64() = operands.push(TypeWord.F64)

internal fun ModuleValidationContext.popV128(): Result<Unit, ModuleValidatorError> = pop(TypeWord.V128)

internal fun ModuleValidationContext.popV128OrThrow() = popOrThrow(TypeWord.V128)

internal fun ModuleValidationContext.pushV128() = operands.push(TypeWord.V128)

internal fun ModuleValidationContext.popMemoryAddress(index: Index.MemoryIndex): Result<Unit, ModuleValidatorError> {
    return memoryType(index).andThen { memory -> pop(memory.addressType.word) }
}

internal fun ModuleValidationContext.popMemoryAddressOrThrow(index: Index.MemoryIndex) {
    popOrThrow(memoryType(index).getOrThrowValidation().addressType.word)
}

internal fun ModuleValidationContext.pushMemoryAddress(index: Index.MemoryIndex): Result<Unit, ModuleValidatorError> {
    return memoryType(index).map { memory -> push(memory.addressType.word) }
}

internal fun ModuleValidationContext.popTableAddress(index: Index.TableIndex): Result<Unit, ModuleValidatorError> {
    return tableType(index).andThen { table -> pop(table.addressType.word) }
}

internal fun ModuleValidationContext.pushTableAddress(index: Index.TableIndex): Result<Unit, ModuleValidatorError> {
    return tableType(index).map { table -> push(table.addressType.word) }
}

internal fun ModuleValidationContext.peekValues(expected: CanonicalResultType): Result<Unit, ModuleValidatorError> {

    val label = labels.peekOrNull() ?: Label.DEFAULT
    val available = operands.depth() - label.operandsDepth

    for (distance in 0 until expected.size) {
        val actual = when {
            distance < available -> operands.peek(distance)
            label.unreachable -> TypeWord.Bottom
            else -> TypeWord.Absent
        }
        if (!matches(actual, expected[expected.size - 1 - distance])) {
            return Err(TypeValidatorError.TypeMismatch)
        }
    }

    return Ok(Unit)
}

internal fun ModuleValidationContext.popValues(
    expected: CanonicalResultType,
    count: Int = expected.size,
): Result<Unit, ModuleValidatorError> {
    for (index in count - 1 downTo 0) {
        if (!matches(popOrAbsent(), expected[index])) {
            return Err(TypeValidatorError.TypeMismatch)
        }
    }
    return Ok(Unit)
}

internal fun ModuleValidationContext.pushValues(
    values: CanonicalResultType,
    count: Int = values.size,
) {
    for (index in 0 until count) {
        operands.push(values[index])
    }
}

internal fun ModuleValidationContext.popAndReplaceValues(
    expected: CanonicalResultType,
    count: Int = expected.size,
): Result<Unit, ModuleValidatorError> {
    return popValues(expected, count).map { pushValues(expected, count) }
}

internal fun ModuleValidationContext.popValuesForward(expected: CanonicalResultType): Result<Unit, ModuleValidatorError> {
    for (index in 0 until expected.size) {
        if (!matches(popOrAbsent(), expected[index])) {
            return Err(TypeValidatorError.TypeMismatch)
        }
    }
    return Ok(Unit)
}

internal fun ModuleValidationContext.unreachable(): Result<Unit, ModuleValidatorError> {
    return labels.peek().map { label ->
        while (operands.depth() > label.operandsDepth) {
            operands.pop()
        }
        label.unreachable = true
    }
}
