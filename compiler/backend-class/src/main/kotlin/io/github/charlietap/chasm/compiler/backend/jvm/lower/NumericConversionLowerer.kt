package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.F32_CONVERT_I64_U
import io.github.charlietap.chasm.compiler.backend.abi.F64_CONVERT_I64_U
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_F32_S
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_F32_U
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_F64_S
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_F64_U
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_SAT_F32_U
import io.github.charlietap.chasm.compiler.backend.abi.I32_TRUNC_SAT_F64_U
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_F32_S
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_F32_U
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_F64_S
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_F64_U
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_SAT_F32_U
import io.github.charlietap.chasm.compiler.backend.abi.I64_TRUNC_SAT_F64_U
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.form.Conversion
import io.github.charlietap.chasm.compiler.backend.analysis.form.NumericForm
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.Instruction

internal fun LowerContext.convert(
    form: NumericForm.Convert,
) {
    val conversion = form.conversion
    push(conversion.source, form.operand)
    when (conversion) {
        Conversion.I32WrapI64 -> emit.insn(Instruction.LongToInt)
        Conversion.I64ExtendI32S -> emit.insn(Instruction.IntToLong)
        Conversion.I64ExtendI32U -> zeroExtend()
        Conversion.I32TruncSatF32S -> emit.insn(Instruction.FloatToInt)
        Conversion.I32TruncSatF64S -> emit.insn(Instruction.DoubleToInt)
        Conversion.I64TruncSatF32S -> emit.insn(Instruction.FloatToLong)
        Conversion.I64TruncSatF64S -> emit.insn(Instruction.DoubleToLong)
        Conversion.I32TruncSatF32U -> emit.invokeStatic(I32_TRUNC_SAT_F32_U)
        Conversion.I32TruncSatF64U -> emit.invokeStatic(I32_TRUNC_SAT_F64_U)
        Conversion.I64TruncSatF32U -> emit.invokeStatic(I64_TRUNC_SAT_F32_U)
        Conversion.I64TruncSatF64U -> emit.invokeStatic(I64_TRUNC_SAT_F64_U)
        Conversion.I32TruncF32S -> trunc(Range(-TWO_31, inclusive = true, TWO_31), double = false, Instruction.FloatToInt, I32_TRUNC_F32_S)
        Conversion.I32TruncF32U -> trunc(Range(-1.0, inclusive = false, TWO_32), double = false, Instruction.FloatToLong, I32_TRUNC_F32_U, Instruction.LongToInt)
        Conversion.I32TruncF64S -> trunc(Range(-TWO_31 - 1, inclusive = false, TWO_31), double = true, Instruction.DoubleToInt, I32_TRUNC_F64_S)
        Conversion.I32TruncF64U -> trunc(Range(-1.0, inclusive = false, TWO_32), double = true, Instruction.DoubleToLong, I32_TRUNC_F64_U, Instruction.LongToInt)
        Conversion.I64TruncF32S -> trunc(Range(-TWO_63, inclusive = true, TWO_63), double = false, Instruction.FloatToLong, I64_TRUNC_F32_S)
        Conversion.I64TruncF32U -> emit.invokeStatic(I64_TRUNC_F32_U)
        Conversion.I64TruncF64S -> trunc(Range(-TWO_63, inclusive = true, TWO_63), double = true, Instruction.DoubleToLong, I64_TRUNC_F64_S)
        Conversion.I64TruncF64U -> emit.invokeStatic(I64_TRUNC_F64_U)
        Conversion.F32ConvertI32S -> emit.insn(Instruction.IntToFloat)
        Conversion.F64ConvertI32S -> emit.insn(Instruction.IntToDouble)
        Conversion.F32ConvertI64S -> emit.insn(Instruction.LongToFloat)
        Conversion.F64ConvertI64S -> emit.insn(Instruction.LongToDouble)
        Conversion.F32ConvertI32U -> {
            zeroExtend()
            emit.insn(Instruction.LongToFloat)
        }
        Conversion.F64ConvertI32U -> {
            zeroExtend()
            emit.insn(Instruction.LongToDouble)
        }
        Conversion.F32ConvertI64U -> emit.invokeStatic(F32_CONVERT_I64_U)
        Conversion.F64ConvertI64U -> emit.invokeStatic(F64_CONVERT_I64_U)
        Conversion.F32DemoteF64 -> emit.insn(Instruction.DoubleToFloat)
        Conversion.F64PromoteF32 -> emit.insn(Instruction.FloatToDouble)
    }
    store(conversion.result, form.destination)
}

private class Range(
    val low: Double,
    val inclusive: Boolean,
    val high: Double,
)

private fun LowerContext.trunc(
    range: Range,
    double: Boolean,
    convert: Instruction,
    helper: MethodRef,
    narrow: Instruction? = null,
) {
    val trap = emit.label()
    val done = emit.label()
    val dup = if (double) Instruction.Dup2 else Instruction.Dup
    emit.insn(dup)
    constant(range.low, double)
    emit.insn(if (double) Instruction.CompareDoubleLess else Instruction.CompareFloatLess)
    emit.branch(if (range.inclusive) Condition.Negative else Condition.NotPositive, trap)
    emit.insn(dup)
    constant(range.high, double)
    emit.insn(if (double) Instruction.CompareDoubleGreater else Instruction.CompareFloatGreater)
    emit.branch(Condition.NotNegative, trap)
    emit.insn(convert)
    if (narrow != null) emit.insn(narrow)
    val result = if (helper.returns == "J") FrameType.Long else FrameType.Int
    emit.place(done, result)
    val origin = position
    val originFusedPart = fusedPart
    outOfLine += {
        emit.place(trap, if (double) FrameType.Double else FrameType.Float)
        emit.enterSiteScope(origin, originFusedPart)
        emit.invokeStatic(helper)
        emit.goto(done)
    }
}

private fun LowerContext.constant(
    value: Double,
    double: Boolean,
) = if (double) emit.double(value.toRawBits()) else emit.float(value.toFloat().toRawBits())

private const val TWO_31 = 2147483648.0
private const val TWO_32 = 4294967296.0
private const val TWO_63 = 9.223372036854775808E18

private fun LowerContext.zeroExtend() {
    emit.insn(Instruction.IntToLong)
    emit.long(0xFFFF_FFFFL)
    emit.insn(Instruction.AndLong)
}
