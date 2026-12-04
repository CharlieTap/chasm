package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.GlobalDeclaration
import io.github.charlietap.chasm.fixture.ast.module.globalIndex
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NumberFolderTest {

    @Test
    fun `an i32 constant folds to its sign extended value`() {

        val folder = NumberFolder(emptyList(), 0)

        assertEquals(-1L, folder.fold(constantExpression(ConstantInstruction.I32Const(-1))))
    }

    @Test
    fun `i32 add wraps at 32 bits`() {

        val folder = NumberFolder(emptyList(), 0)

        val bits = folder.fold(
            constantExpression(
                ConstantInstruction.I32Const(Int.MAX_VALUE),
                ConstantInstruction.I32Const(1),
                ConstantInstruction.I32Add,
            ),
        )

        assertEquals(Int.MIN_VALUE.toLong(), bits)
    }

    @Test
    fun `an f32 constant folds to its sign extended bits`() {

        val folder = NumberFolder(emptyList(), 0)

        assertEquals(-1_082_130_432L, folder.fold(constantExpression(ConstantInstruction.F32Const(-1_082_130_432))))
    }

    @Test
    fun `a global get of a defined immutable number global folds to that global's value`() {

        val folder = NumberFolder(
            listOf(GlobalDeclaration(globalType(i32ValueType(), constMutability()), constantExpression(ConstantInstruction.I32Const(7)))),
            1,
        )

        assertEquals(7L, folder.fold(constantExpression(ConstantInstruction.GlobalGet(globalIndex(1u)))))
    }

    @Test
    fun `a global get of an imported global does not fold`() {

        val folder = NumberFolder(
            listOf(GlobalDeclaration(globalType(i32ValueType(), constMutability()), constantExpression(ConstantInstruction.I32Const(7)))),
            1,
        )

        assertNull(folder.fold(constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u)))))
    }

    @Test
    fun `a global get of a mutable global does not fold`() {

        val folder = NumberFolder(
            listOf(GlobalDeclaration(globalType(i32ValueType(), varMutability()), constantExpression(ConstantInstruction.I32Const(7)))),
            0,
        )

        assertNull(folder.fold(constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u)))))
    }

    @Test
    fun `a v128 constant does not fold`() {

        val folder = NumberFolder(emptyList(), 0)

        assertNull(folder.fold(constantExpression(ConstantInstruction.V128Const(1L, 2L))))
    }

    @Test
    fun `ref null does not fold`() {

        val folder = NumberFolder(emptyList(), 0)

        assertNull(folder.fold(constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Func))))
    }
}
