package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.DefinedTypeIndices
import io.github.charlietap.chasm.compiled.format.HeapTypeEncoder
import io.github.charlietap.chasm.compiled.format.ProgramOpcode
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.fixture.ast.module.functionIndex
import io.github.charlietap.chasm.fixture.ast.module.globalIndex
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertEquals

class ValueSourcePlannerTest {

    @Test
    fun `a lone ref func is a function source`() {

        val planner = ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList()))))

        val source = planner.source(constantExpression(ConstantInstruction.RefFunc(functionIndex(2u))))

        assertEquals(ValueSource.Function(2), source)
    }

    @Test
    fun `a lone global get of an imported global is a global source`() {

        val planner = ValueSourcePlanner(NumberFolder(emptyList(), 1), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList()))))

        val source = planner.source(constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u))))

        assertEquals(ValueSource.Global(0), source)
    }

    @Test
    fun `ref null is a program`() {

        val planner = ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList()))))

        val source = planner.source(constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Extern)))

        assertEquals(ValueSource.Program(0), source)
        assertEquals(listOf(ConstantProgram(byteArrayOf(ProgramOpcode.REF_NULL.toByte()), longArrayOf(2L))), planner.programs())
    }

    @Test
    fun `two equal programs share one index`() {

        val planner = ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList()))))

        val first = planner.source(constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Func)))
        val second = planner.source(constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Func)))

        assertEquals(ValueSource.Program(0), first)
        assertEquals(ValueSource.Program(0), second)
        assertEquals(1, planner.programs().size)
    }
}
