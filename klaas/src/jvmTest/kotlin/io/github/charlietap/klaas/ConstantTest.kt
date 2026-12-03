package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertEquals

private val CLASS = ClassType("Ljava/lang/Class;")

@Burst
class ConstantTest {

    enum class Constant(
        val returns: ValueType,
        val kind: LocalKind,
        val codeBytes: Int,
        val expected: Any,
        val emit: CodeEmitter.() -> Unit,
    ) {
        INT_MINUS_ONE(JvmType.Int, LocalKind.Int, 1, -1, { const(-1) }),
        INT_FIVE(JvmType.Int, LocalKind.Int, 1, 5, { const(5) }),
        INT_SIX(JvmType.Int, LocalKind.Int, 2, 6, { const(6) }),
        BYTE_MIN(JvmType.Int, LocalKind.Int, 2, -128, { const(-128) }),
        BYTE_MAX(JvmType.Int, LocalKind.Int, 2, 127, { const(127) }),
        SHORT_ABOVE_A_BYTE(JvmType.Int, LocalKind.Int, 3, 128, { const(128) }),
        SHORT_MIN(JvmType.Int, LocalKind.Int, 3, -32768, { const(-32768) }),
        SHORT_MAX(JvmType.Int, LocalKind.Int, 3, 32767, { const(32767) }),
        POOLED_INT_ABOVE_A_SHORT(JvmType.Int, LocalKind.Int, 3, 32768, { const(32768) }),
        POOLED_INT_MIN(JvmType.Int, LocalKind.Int, 3, Int.MIN_VALUE, { const(Int.MIN_VALUE) }),
        POOLED_INT_MAX(JvmType.Int, LocalKind.Int, 3, Int.MAX_VALUE, { const(Int.MAX_VALUE) }),
        INT_PATCHED_TO_A_SHORT(JvmType.Int, LocalKind.Int, 3, 42, { patch(patchableInt(), 42) }),
        INT_PATCHED_TO_A_POOLED_INT(JvmType.Int, LocalKind.Int, 3, 1_000_000, { patch(patchableInt(), 1_000_000) }),
        LONG_ZERO(JvmType.Long, LocalKind.Long, 1, 0L, { const(0L) }),
        LONG_ONE(JvmType.Long, LocalKind.Long, 1, 1L, { const(1L) }),
        LONG_MINUS_ONE(JvmType.Long, LocalKind.Long, 3, -1L, { const(-1L) }),
        LONG_TWO(JvmType.Long, LocalKind.Long, 3, 2L, { const(2L) }),
        LONG_MIN(JvmType.Long, LocalKind.Long, 3, Long.MIN_VALUE, { const(Long.MIN_VALUE) }),
        LONG_MAX(JvmType.Long, LocalKind.Long, 3, Long.MAX_VALUE, { const(Long.MAX_VALUE) }),
        FLOAT_ZERO(JvmType.Float, LocalKind.Float, 1, 0, { const(0f) }),
        FLOAT_ONE(JvmType.Float, LocalKind.Float, 1, 1f.toRawBits(), { const(1f) }),
        FLOAT_TWO(JvmType.Float, LocalKind.Float, 1, 2f.toRawBits(), { const(2f) }),
        FLOAT_NEGATIVE_ZERO(JvmType.Float, LocalKind.Float, 3, (-0f).toRawBits(), { const(-0f) }),
        FLOAT_HALF(JvmType.Float, LocalKind.Float, 3, 0.5f.toRawBits(), { const(0.5f) }),
        FLOAT_NAN_WITH_A_PAYLOAD(JvmType.Float, LocalKind.Float, 3, 0x7FC12345, { constFloatBits(0x7FC12345) }),
        DOUBLE_ZERO(JvmType.Double, LocalKind.Double, 1, 0L, { const(0.0) }),
        DOUBLE_ONE(JvmType.Double, LocalKind.Double, 1, 1.0.toRawBits(), { const(1.0) }),
        DOUBLE_NEGATIVE_ZERO(JvmType.Double, LocalKind.Double, 3, (-0.0).toRawBits(), { const(-0.0) }),
        DOUBLE_TWO(JvmType.Double, LocalKind.Double, 3, 2.0.toRawBits(), { const(2.0) }),
        DOUBLE_NAN_WITH_A_PAYLOAD(JvmType.Double, LocalKind.Double, 3, 0x7FF8000000012345L, { constDoubleBits(0x7FF8000000012345L) }),
        DOUBLE_MAX(JvmType.Double, LocalKind.Double, 3, Double.MAX_VALUE.toRawBits(), { constDoubleBits(Double.MAX_VALUE.toRawBits()) }),
        DOUBLE_SUM(JvmType.Double, LocalKind.Double, 7, 3.5.toRawBits(), {
            const(1.5)
            const(2.0)
            instruction(Instruction.AddDouble)
        }),
        STRING_WITH_NUL_AND_SURROGATES(JvmType.String, LocalKind.Reference, 3, "a\u0000b😀\uD800c", { const("a\u0000b😀\uD800c") }),
        CLASS_LITERAL(CLASS, LocalKind.Reference, 3, String::class.java, { const(JvmType.String) }),
    }

    @Test
    fun `a constant keeps its value and takes its shortest encoding`(
        case: Constant,
    ) {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "constant", case.returns))
        case.emit(code)
        assertEquals(case.codeBytes, code.codeBytes)
        code.returnValue(case.kind)
        code.finish()

        val value = call(klass.finish(), "constant")
        val bits = when (value) {
            is Float -> {
                value.toRawBits()
            }
            is Double -> {
                value.toRawBits()
            }
            else -> {
                value
            }
        }
        assertEquals(case.expected, bits)
    }
}
