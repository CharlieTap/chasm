package io.github.charlietap.chasm.fixture.ast.instruction

import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.fixture.ast.module.functionIndex
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.referenceTypeWord
import io.github.charlietap.chasm.type.table.TypeWord

fun referenceInstruction() = refEqInstruction()

fun refEqInstruction() = ReferenceInstruction.RefEq

fun refTestInstruction(
    referenceType: TypeWord = referenceTypeWord(),
) = ReferenceInstruction.RefTest(
    referenceType = referenceType,
)

fun refNullInstruction(
    type: TypeWord = abstractTypeWord(nullable = true),
) = ReferenceInstruction.RefNull(
    type = type,
)

fun refIsNullInstruction() = ReferenceInstruction.RefIsNull

fun refAsNonNullInstruction() = ReferenceInstruction.RefAsNonNull

fun refFuncInstruction(
    funcIdx: Index.FunctionIndex = functionIndex(),
) = ReferenceInstruction.RefFunc(
    funcIdx = funcIdx,
)

fun refCastInstruction(
    referenceType: TypeWord = referenceTypeWord(),
) = ReferenceInstruction.RefCast(
    referenceType = referenceType,
)

fun prefixedReferenceInstruction() = refTestInstruction()
