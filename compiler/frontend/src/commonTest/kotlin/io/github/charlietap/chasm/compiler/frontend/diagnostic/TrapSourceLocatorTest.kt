package io.github.charlietap.chasm.compiler.frontend.diagnostic

import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import kotlin.test.Test
import kotlin.test.assertEquals

class TrapSourceLocatorTest {

    @Test
    fun `the first fused part is the first trapping instruction`() {

        val body = listOf(NumericInstruction.I32Add, NumericInstruction.I32DivS, NumericInstruction.I32Add, NumericInstruction.I32RemU)

        assertEquals(1, TrapSourceLocator().sourceIndex(body, start = 0, end = 4, fusedPart = 0))
    }

    @Test
    fun `the second fused part is the second trapping instruction`() {

        val body = listOf(NumericInstruction.I32Add, NumericInstruction.I32DivS, NumericInstruction.I32Add, NumericInstruction.I32RemU)

        assertEquals(3, TrapSourceLocator().sourceIndex(body, start = 0, end = 4, fusedPart = 1))
    }

    @Test
    fun `a fused part beyond the range is the last trapping instruction`() {

        val body = listOf(NumericInstruction.I32Add, NumericInstruction.I32DivS, NumericInstruction.I32Add, NumericInstruction.I32RemU)

        assertEquals(3, TrapSourceLocator().sourceIndex(body, start = 0, end = 4, fusedPart = 2))
    }

    @Test
    fun `a range without a trapping instruction is its start`() {

        val body = listOf(NumericInstruction.I32Add, NumericInstruction.I32Add, NumericInstruction.I32Add)

        assertEquals(1, TrapSourceLocator().sourceIndex(body, start = 1, end = 3))
    }

    @Test
    fun `an empty range has no source`() {

        val body = listOf(NumericInstruction.I32DivS)

        assertEquals(NO_SOURCE_INDEX, TrapSourceLocator().sourceIndex(body, start = 0, end = 0))
    }
}
