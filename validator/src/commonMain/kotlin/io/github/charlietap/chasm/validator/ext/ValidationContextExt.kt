package io.github.charlietap.chasm.validator.ext

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.andThen
import com.github.michaelbull.result.getOrElse
import com.github.michaelbull.result.map
import com.github.michaelbull.result.toResultOr
import io.github.charlietap.chasm.ast.instruction.BlockType
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.FunctionValidatorError
import io.github.charlietap.chasm.validator.error.InstructionValidatorError
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import io.github.charlietap.chasm.validator.type.InitializationStatus
import io.github.charlietap.chasm.validator.type.LocalType

internal fun ModuleValidationContext.typeId(typeIndex: Index.TypeIndex): Result<Int, ModuleValidatorError> {

    val id = types.id(typeIndex.idx.toInt())

    return if (id == TypeWord.UNKNOWN_ID) {
        Err(TypeValidatorError.UnknownType(typeIndex))
    } else {
        Ok(id)
    }
}

internal fun ModuleValidationContext.typeId(functionIndex: Index.FunctionIndex): Result<Int, ModuleValidatorError> {

    val id = functions.getOrElse(functionIndex.idx.toInt()) { TypeWord.UNKNOWN_ID }

    return if (id == TypeWord.UNKNOWN_ID) {
        Err(FunctionValidatorError.UnknownType)
    } else {
        Ok(id)
    }
}

internal fun ModuleValidationContext.structTypeId(typeIndex: Index.TypeIndex): Result<Int, ModuleValidatorError> {
    return typeId(typeIndex, CompositeKind.Struct)
}

internal fun ModuleValidationContext.arrayTypeId(typeIndex: Index.TypeIndex): Result<Int, ModuleValidatorError> {
    return typeId(typeIndex, CompositeKind.Array)
}

private fun ModuleValidationContext.typeId(
    typeIndex: Index.TypeIndex,
    kind: CompositeKind,
): Result<Int, ModuleValidatorError> {
    return typeId(typeIndex).andThen { id ->
        if (types.table.compositeKind(id) == kind) {
            Ok(id)
        } else {
            Err(TypeValidatorError.TypeMismatch)
        }
    }
}

internal fun ModuleValidationContext.structField(
    id: Int,
    fieldIndex: Index.FieldIndex,
): Result<TypeWord, ModuleValidatorError> {

    val index = fieldIndex.idx.toInt()

    return if (index in 0 until types.table.fieldCount(id)) {
        Ok(types.table.field(id, index))
    } else {
        Err(TypeValidatorError.TypeMismatch)
    }
}

internal fun ModuleValidationContext.arrayElement(id: Int): TypeWord {
    return types.table.field(id, 0)
}

internal fun ModuleValidationContext.functionType(functionIndex: Index.FunctionIndex): Result<CanonicalFunctionType, ModuleValidatorError> {
    return knownFunctionType(functions.getOrElse(functionIndex.idx.toInt()) { TypeWord.UNKNOWN_ID })
}

internal fun ModuleValidationContext.functionType(typeIndex: Index.TypeIndex): Result<CanonicalFunctionType, ModuleValidatorError> {
    return knownFunctionType(types.id(typeIndex.idx.toInt()))
}

internal fun ModuleValidationContext.functionType(blockType: BlockType): Result<CanonicalFunctionType, ModuleValidatorError> {
    return when (blockType) {
        BlockType.Empty -> Ok(CanonicalFunctionType(CanonicalResultType.Empty, CanonicalResultType.Empty))
        is BlockType.ValType -> Ok(CanonicalFunctionType(CanonicalResultType.Empty, CanonicalResultType(blockType.valueType)))
        is BlockType.SignedTypeIndex -> knownFunctionType(types.id(blockType.typeIndex))
    }
}

private fun ModuleValidationContext.knownFunctionType(id: Int): Result<CanonicalFunctionType, ModuleValidatorError> {

    val known = id != TypeWord.UNKNOWN_ID && types.table.compositeKind(id) == CompositeKind.Function

    return if (known) {
        Ok(functionType(id))
    } else {
        Err(FunctionValidatorError.UnknownType)
    }
}

internal inline fun ModuleValidationContext.globalType(
    index: Index.GlobalIndex,
): Result<TypeWord, ModuleValidatorError> {
    val globalIndex = index.idx.toInt()
    if (globalIndex < 0 || globalIndex >= visibleGlobalCount) return Err(InstructionValidatorError.UnknownGlobal)
    return Ok(globals[globalIndex])
}

internal inline fun ModuleValidationContext.memoryType(
    index: Index.MemoryIndex,
): Result<MemoryType, ModuleValidatorError> {
    return memories.getOrNull(index.idx.toInt()).toResultOr {
        InstructionValidatorError.UnknownMemory
    }
}

internal inline fun ModuleValidationContext.elementSegmentType(): Result<TypeWord, ModuleValidatorError> {
    return elementSegmentType.toResultOr {
        InstructionValidatorError.UnknownElementSegment
    }
}

internal inline fun ModuleValidationContext.localType(
    index: Index.LocalIndex,
): Result<LocalType, ModuleValidatorError> {
    return locals.getOrNull(index.idx.toInt()).toResultOr {
        InstructionValidatorError.UnknownLocal
    }
}

internal inline fun ModuleValidationContext.initializeLocal(
    index: Index.LocalIndex,
): Result<LocalType, ModuleValidatorError> {
    return localType(index).map { localType ->
        if (localType.status == InitializationStatus.UNSET) {
            localType.status = InitializationStatus.SET
            localChanges += index.idx.toInt()
        }
        localType
    }
}

internal inline fun ModuleValidationContext.referenceType(
    index: Index.ElementIndex,
): Result<TypeWord, ModuleValidatorError> {
    return elems.getOrNull(index.idx.toInt()).toResultOr {
        InstructionValidatorError.UnknownElementSegment
    }
}

internal inline fun ModuleValidationContext.expressionResultType(): Result<CanonicalResultType, ModuleValidatorError> {
    return expressionResultType.toResultOr {
        TypeValidatorError.TypeMismatch
    }
}

internal inline fun ModuleValidationContext.resultType(): Result<CanonicalResultType, ModuleValidatorError> {
    return result.toResultOr {
        TypeValidatorError.TypeMismatch
    }
}

internal inline fun ModuleValidationContext.tableType(
    index: Index.TableIndex,
): Result<CanonicalTableType, ModuleValidatorError> {
    return tables.getOrNull(index.idx.toInt()).toResultOr {
        InstructionValidatorError.UnknownTable
    }
}

internal inline fun ModuleValidationContext.tagType(
    index: Index.TagIndex,
): Result<ModuleTagType, ModuleValidatorError> {
    return tags.getOrNull(index.idx.toInt()).toResultOr {
        InstructionValidatorError.UnknownTag
    }
}

internal fun ModuleValidationContext.matches(
    actual: TypeWord,
    expected: TypeWord,
): Boolean {
    return types.table.matches(actual, expected)
}

internal fun ModuleValidationContext.matches(
    actual: CanonicalResultType,
    expected: CanonicalResultType,
): Boolean {

    if (actual.size != expected.size) {
        return false
    }

    for (index in 0 until expected.size) {
        if (!matches(actual[index], expected[index])) {
            return false
        }
    }

    return true
}

internal fun ModuleValidationContext.hierarchyTop(word: TypeWord): Result<TypeWord, ModuleValidatorError> {

    val code = if (word.isConcrete) types.table.compositeKind(word.id).top else word.code

    val top = when (code) {
        TypeCode.NO_FUNC, TypeCode.FUNC -> TypeCode.FUNC
        TypeCode.NO_EXTERN, TypeCode.EXTERN -> TypeCode.EXTERN
        TypeCode.NO_EXN, TypeCode.EXN -> TypeCode.EXN
        TypeCode.BOTTOM -> return Err(TypeValidatorError.TypeMismatch)
        else -> TypeCode.ANY
    }

    return Ok(TypeWord.abstract(top, nullable = true))
}
