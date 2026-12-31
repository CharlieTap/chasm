package io.github.charlietap.chasm.compiler.frontend

import com.github.michaelbull.result.unwrap
import io.github.charlietap.chasm.ast.instruction.BlockType
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.instruction.Instruction
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ParametricInstruction
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.HeapType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.github.charlietap.chasm.cir.Instruction as CirInstruction
import io.github.charlietap.chasm.cir.ReferenceInstruction as CirReferenceInstruction

class ReferenceConditionsTest {

    @Test
    fun `a null test consumed by an if jumps on a non null reference`() {

        val code = compile(
            AbstractHeapType.Eq,
            AbstractHeapType.Eq,
            listOf(
                VariableInstruction.LocalGet(Index.LocalIndex(0u)),
                ReferenceInstruction.RefIsNull,
                ControlInstruction.If(BlockType.ValType(i32TypeWord())),
                NumericInstruction.I32Const(1),
                ControlInstruction.Else,
                NumericInstruction.I32Const(0),
                ControlInstruction.End(1),
            ),
        )

        assertEquals(1, code.count { instruction -> instruction is AdminInstruction.JumpOnNonNullS })
        assertTrue(code.none { instruction -> instruction is CirReferenceInstruction.RefIsNullS })
    }

    @Test
    fun `a null test consumed by a branch if jumps on a null reference`() {

        val code = compile(
            AbstractHeapType.Eq,
            AbstractHeapType.Eq,
            listOf(
                ControlInstruction.Block(BlockType.ValType(i32TypeWord())),
                NumericInstruction.I32Const(7),
                VariableInstruction.LocalGet(Index.LocalIndex(0u)),
                ReferenceInstruction.RefIsNull,
                ControlInstruction.BrIf(Index.LabelIndex(0u)),
                ParametricInstruction.Drop,
                NumericInstruction.I32Const(9),
                ControlInstruction.End(1),
            ),
        )

        assertEquals(1, code.count { instruction -> instruction is AdminInstruction.JumpOnNullS })
        assertTrue(code.none { instruction -> instruction is CirReferenceInstruction.RefIsNullS })
    }

    @Test
    fun `a null test whose result is stored stays a null test`() {

        val code = compile(
            AbstractHeapType.Eq,
            AbstractHeapType.Eq,
            listOf(
                VariableInstruction.LocalGet(Index.LocalIndex(0u)),
                ReferenceInstruction.RefIsNull,
            ),
        )

        assertEquals(1, code.count { instruction -> instruction is CirReferenceInstruction.RefIsNullS })
    }

    @Test
    fun `reference equality may meet i31 only when both operands may hold one`() {

        assertEquals(true, refEq(AbstractHeapType.Eq, AbstractHeapType.Eq).mayBeI31)
        assertEquals(true, refEq(AbstractHeapType.I31, AbstractHeapType.Eq).mayBeI31)
        assertEquals(false, refEq(AbstractHeapType.Struct, AbstractHeapType.Eq).mayBeI31)
        assertEquals(false, refEq(AbstractHeapType.Eq, AbstractHeapType.Array).mayBeI31)
        assertEquals(false, refEq(AbstractHeapType.None, AbstractHeapType.Eq).mayBeI31)
    }

    private fun refEq(
        first: HeapType,
        second: HeapType,
    ): CirReferenceInstruction.RefEqSs {

        val code = compile(
            first,
            second,
            listOf(
                VariableInstruction.LocalGet(Index.LocalIndex(0u)),
                VariableInstruction.LocalGet(Index.LocalIndex(1u)),
                ReferenceInstruction.RefEq,
            ),
        )

        return code.filterIsInstance<CirReferenceInstruction.RefEqSs>().single()
    }

    private fun compile(
        first: HeapType,
        second: HeapType,
        body: List<Instruction>,
    ): List<CirInstruction> {

        val type = functionRecursiveType(
            functionType(
                params = resultType(listOf(referenceValueType(refNullReferenceType(first)), referenceValueType(refNullReferenceType(second)))),
                results = resultType(listOf(i32ValueType())),
            ),
        )
        val module = module(types = moduleTypes(listOf(type)), functions = listOf(function(body = Expression(body))))

        return ModuleCompiler(module).unwrap().functions[0].instructions.toList()
    }
}
