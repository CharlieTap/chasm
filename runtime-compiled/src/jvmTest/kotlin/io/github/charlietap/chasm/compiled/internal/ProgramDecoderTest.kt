package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.format.ProgramOpcode
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ProgramDecoderTest {

    @Test
    fun `numeric constants decode to their instructions`() {

        val program = ConstantProgram(
            byteArrayOf(
                ProgramOpcode.I32_CONST.toByte(),
                ProgramOpcode.I64_CONST.toByte(),
                ProgramOpcode.F32_CONST.toByte(),
                ProgramOpcode.F64_CONST.toByte(),
            ),
            longArrayOf(-7L, Long.MIN_VALUE, 0x3F800000L, 0x3FF0000000000000L),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(
                listOf(
                    ConstantInstruction.I32Const(-7),
                    ConstantInstruction.I64Const(Long.MIN_VALUE),
                    ConstantInstruction.F32Const(0x3F800000),
                    ConstantInstruction.F64Const(0x3FF0000000000000L),
                ),
            ),
            expression,
        )
    }

    @Test
    fun `integer arithmetic decodes to its instructions`() {

        val program = ConstantProgram(
            byteArrayOf(
                ProgramOpcode.I32_ADD.toByte(),
                ProgramOpcode.I32_SUB.toByte(),
                ProgramOpcode.I32_MUL.toByte(),
                ProgramOpcode.I64_ADD.toByte(),
                ProgramOpcode.I64_SUB.toByte(),
                ProgramOpcode.I64_MUL.toByte(),
            ),
            LongArray(6),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(
                listOf(
                    ConstantInstruction.I32Add,
                    ConstantInstruction.I32Sub,
                    ConstantInstruction.I32Mul,
                    ConstantInstruction.I64Add,
                    ConstantInstruction.I64Sub,
                    ConstantInstruction.I64Mul,
                ),
            ),
            expression,
        )
    }

    @Test
    fun `global and function references decode to their instructions`() {

        val program = ConstantProgram(
            byteArrayOf(ProgramOpcode.GLOBAL_GET.toByte(), ProgramOpcode.REF_FUNC.toByte()),
            longArrayOf(3L, 5L),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(
                listOf(
                    ConstantInstruction.GlobalGet(Index.GlobalIndex(3u)),
                    ConstantInstruction.RefFunc(Index.FunctionIndex(5u)),
                ),
            ),
            expression,
        )
    }

    @Test
    fun `a null reference decodes to its instruction`() {

        val program = ConstantProgram(
            byteArrayOf(ProgramOpcode.REF_NULL.toByte()),
            longArrayOf(0L),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(ConstantExpression(listOf(ConstantInstruction.RefNull)), expression)
    }

    @Test
    fun `struct and array allocations decode to their instructions`() {

        val program = ConstantProgram(
            byteArrayOf(
                ProgramOpcode.STRUCT_NEW.toByte(),
                ProgramOpcode.STRUCT_NEW_DEFAULT.toByte(),
                ProgramOpcode.ARRAY_NEW.toByte(),
                ProgramOpcode.ARRAY_NEW_DEFAULT.toByte(),
            ),
            longArrayOf(1L, 2L, 3L, 4L),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(
                listOf(
                    ConstantInstruction.StructNew(Index.TypeIndex(1u)),
                    ConstantInstruction.StructNewDefault(Index.TypeIndex(2u)),
                    ConstantInstruction.ArrayNew(Index.TypeIndex(3u)),
                    ConstantInstruction.ArrayNewDefault(Index.TypeIndex(4u)),
                ),
            ),
            expression,
        )
    }

    @Test
    fun `i31 references and extern conversions decode to their instructions`() {

        val program = ConstantProgram(
            byteArrayOf(
                ProgramOpcode.REF_I31.toByte(),
                ProgramOpcode.ANY_CONVERT_EXTERN.toByte(),
                ProgramOpcode.EXTERN_CONVERT_ANY.toByte(),
            ),
            LongArray(3),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(
                listOf(
                    ConstantInstruction.RefI31,
                    ConstantInstruction.AnyConvertExtern,
                    ConstantInstruction.ExternConvertAny,
                ),
            ),
            expression,
        )
    }

    @Test
    fun `a v128 constant consumes two entries`() {

        val program = ConstantProgram(
            byteArrayOf(ProgramOpcode.V128_CONST_LOW.toByte(), ProgramOpcode.V128_CONST_HIGH.toByte(), ProgramOpcode.I32_CONST.toByte()),
            longArrayOf(11L, 22L, 33L),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(listOf(ConstantInstruction.V128Const(11L, 22L), ConstantInstruction.I32Const(33))),
            expression,
        )
    }

    @Test
    fun `a v128 low half without its high half is malformed`() {

        val ending = ConstantProgram(byteArrayOf(ProgramOpcode.V128_CONST_LOW.toByte()), longArrayOf(11L))
        val followed = ConstantProgram(
            byteArrayOf(ProgramOpcode.V128_CONST_LOW.toByte(), ProgramOpcode.I32_CONST.toByte()),
            longArrayOf(11L, 22L),
        )

        assertFailsWith<MalformedModuleTableException> {
            ProgramDecoder().expression(ending)
        }
        assertFailsWith<MalformedModuleTableException> {
            ProgramDecoder().expression(followed)
        }
    }

    @Test
    fun `an unknown opcode is malformed`() {

        val program = ConstantProgram(byteArrayOf(99), longArrayOf(0L))

        val failure = assertFailsWith<MalformedModuleTableException> {
            ProgramDecoder().expression(program)
        }

        assertEquals("unknown program opcode 99", failure.reason)
    }

    @Test
    fun `an array new fixed operand splits into type and size`() {

        val program = ConstantProgram(
            byteArrayOf(ProgramOpcode.ARRAY_NEW_FIXED.toByte()),
            longArrayOf((7L shl 32) or 0xFFFFFFFEL),
        )

        val expression = ProgramDecoder().expression(program)

        assertEquals(
            ConstantExpression(listOf(ConstantInstruction.ArrayNewFixed(Index.TypeIndex(7u), 0xFFFFFFFEu))),
            expression,
        )
    }
}
