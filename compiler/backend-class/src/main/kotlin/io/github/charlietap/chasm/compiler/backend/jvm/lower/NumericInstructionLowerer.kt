package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.DIVIDE_BY_ZERO
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.F32_TRUNC
import io.github.charlietap.chasm.compiler.backend.abi.F64_TRUNC
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.I64_MUL_WIDE_HIGH_S
import io.github.charlietap.chasm.compiler.backend.abi.I64_MUL_WIDE_HIGH_U
import io.github.charlietap.chasm.compiler.backend.abi.INTEGER_OVERFLOW
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.INT_BIT_COUNT
import io.github.charlietap.chasm.compiler.backend.abi.INT_DIVIDE_UNSIGNED
import io.github.charlietap.chasm.compiler.backend.abi.INT_LEADING_ZEROS
import io.github.charlietap.chasm.compiler.backend.abi.INT_TRAILING_ZEROS
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BIT_COUNT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_DIVIDE_UNSIGNED
import io.github.charlietap.chasm.compiler.backend.abi.LONG_LEADING_ZEROS
import io.github.charlietap.chasm.compiler.backend.abi.LONG_REMAINDER_UNSIGNED
import io.github.charlietap.chasm.compiler.backend.abi.LONG_TRAILING_ZEROS
import io.github.charlietap.chasm.compiler.backend.abi.MATH_CEIL
import io.github.charlietap.chasm.compiler.backend.abi.MATH_FLOOR
import io.github.charlietap.chasm.compiler.backend.abi.MATH_MAX_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MATH_MAX_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.MATH_MIN_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MATH_MIN_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.MATH_RINT
import io.github.charlietap.chasm.compiler.backend.abi.MATH_SQRT
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.form.BinaryOperation
import io.github.charlietap.chasm.compiler.backend.analysis.form.NumericForm
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.UnaryOperation
import io.github.charlietap.chasm.compiler.backend.analysis.form.WideOperation
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind

internal fun lowerNumericInstruction(
    context: LowerContext,
) {
    when (val form = context.forms.numeric(context.position)) {
        is NumericForm.Constant -> context.copyToSlot(form.destination, Operand.Immediate(form.bits))
        is NumericForm.BitFieldExtract -> context.bitFieldExtract(form)
        is NumericForm.Unary -> context.unary(form)
        is NumericForm.Binary -> context.binary(form)
        is NumericForm.Compare -> context.compare(form)
        is NumericForm.Convert -> context.convert(form)
        is NumericForm.Wide -> context.wide(form)
    }
}

private fun LowerContext.bitFieldExtract(
    form: NumericForm.BitFieldExtract,
) {
    pushInt(form.operand)
    emit.int(form.shift)
    emit.insn(Instruction.UshrInt)
    emit.int(form.mask)
    emit.insn(Instruction.AndInt)
    storeInt(form.destination)
}

private fun LowerContext.unary(
    form: NumericForm.Unary,
) {
    val type = form.type
    when (form.operation) {
        UnaryOperation.Abs -> {
            absolute(form)
            return
        }
        UnaryOperation.Neg -> {
            negate(form)
            return
        }
        UnaryOperation.Extend32S -> {
            pushInt(form.operand)
            emit.insn(Instruction.IntToLong)
            storeLong(form.destination)
            return
        }
        else -> Unit
    }
    push(type, form.operand)
    when (type) {
        NumberType.I32 -> when (form.operation) {
            UnaryOperation.Clz -> emit.invokeStatic(INT_LEADING_ZEROS)
            UnaryOperation.Ctz -> emit.invokeStatic(INT_TRAILING_ZEROS)
            UnaryOperation.Popcnt -> emit.invokeStatic(INT_BIT_COUNT)
            UnaryOperation.Extend8S -> emit.insn(Instruction.IntToByte)
            UnaryOperation.Extend16S -> emit.insn(Instruction.IntToShort)
            else -> unsupported(form)
        }
        NumberType.I64 -> when (form.operation) {
            UnaryOperation.Clz -> invokeWidened(LONG_LEADING_ZEROS)
            UnaryOperation.Ctz -> invokeWidened(LONG_TRAILING_ZEROS)
            UnaryOperation.Popcnt -> invokeWidened(LONG_BIT_COUNT)
            UnaryOperation.Extend8S -> narrowed(Instruction.IntToByte)
            UnaryOperation.Extend16S -> narrowed(Instruction.IntToShort)
            else -> unsupported(form)
        }
        NumberType.F32 -> when (form.operation) {
            UnaryOperation.Ceil -> throughDouble(MATH_CEIL)
            UnaryOperation.Floor -> throughDouble(MATH_FLOOR)
            UnaryOperation.Nearest -> throughDouble(MATH_RINT)
            UnaryOperation.Sqrt -> throughDouble(MATH_SQRT)
            UnaryOperation.Trunc -> emit.invokeStatic(F32_TRUNC)
            else -> unsupported(form)
        }
        NumberType.F64 -> when (form.operation) {
            UnaryOperation.Ceil -> emit.invokeStatic(MATH_CEIL)
            UnaryOperation.Floor -> emit.invokeStatic(MATH_FLOOR)
            UnaryOperation.Nearest -> emit.invokeStatic(MATH_RINT)
            UnaryOperation.Sqrt -> emit.invokeStatic(MATH_SQRT)
            UnaryOperation.Trunc -> emit.invokeStatic(F64_TRUNC)
            else -> unsupported(form)
        }
        else -> unsupported(form)
    }
    store(type, form.destination)
}

private fun LowerContext.negate(form: NumericForm.Unary) {
    when (form.type) {
        NumberType.F32 -> {
            pushFloat(form.operand)
            emit.insn(Instruction.NegFloat)
            storeFloat(form.destination)
        }
        NumberType.F64 -> {
            pushDouble(form.operand)
            emit.insn(Instruction.NegDouble)
            storeDouble(form.destination)
        }
        else -> unsupported(form)
    }
}

private fun LowerContext.absolute(form: NumericForm.Unary) {
    when (form.type) {
        NumberType.F32 -> {
            pushFloat(form.operand)
            emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
            emit.int(Int.MAX_VALUE)
            emit.insn(Instruction.AndInt)
            emit.invokeStatic(INT_BITS_TO_FLOAT)
            storeFloat(form.destination)
        }
        NumberType.F64 -> {
            pushDouble(form.operand)
            emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
            emit.long(Long.MAX_VALUE)
            emit.insn(Instruction.AndLong)
            emit.invokeStatic(LONG_BITS_TO_DOUBLE)
            storeDouble(form.destination)
        }
        else -> unsupported(form)
    }
}

private fun LowerContext.invokeWidened(
    method: MethodRef,
) {
    emit.invokeStatic(method)
    emit.insn(Instruction.IntToLong)
}

private fun LowerContext.narrowed(
    narrowing: Instruction,
) {
    emit.insn(Instruction.LongToInt)
    emit.insn(narrowing)
    emit.insn(Instruction.IntToLong)
}

private fun LowerContext.throughDouble(
    method: MethodRef,
) {
    emit.insn(Instruction.FloatToDouble)
    emit.invokeStatic(method)
    emit.insn(Instruction.DoubleToFloat)
}

private fun LowerContext.binary(
    form: NumericForm.Binary,
) {
    val type = form.type
    when (form.operation) {
        BinaryOperation.DivS, BinaryOperation.DivU, BinaryOperation.RemS, BinaryOperation.RemU -> {
            val divisor = form.constantDivisor()
            if (divisor == 0L) {
                emit.goto(trapLabel(DIVIDE_BY_ZERO))
            } else {
                divide(form, divisor)
            }
            return
        }
        BinaryOperation.Rotl, BinaryOperation.Rotr -> {
            rotate(form)
            return
        }
        else -> Unit
    }
    push(type, form.left)
    if (type == NumberType.I64 && form.operation.takesIntCount()) {
        pushInt(form.right)
    } else {
        push(type, form.right)
    }
    when (type) {
        NumberType.I32 -> when (form.operation) {
            BinaryOperation.Add -> emit.insn(Instruction.AddInt)
            BinaryOperation.Sub -> emit.insn(Instruction.SubInt)
            BinaryOperation.Mul -> emit.insn(Instruction.MulInt)
            BinaryOperation.And -> emit.insn(Instruction.AndInt)
            BinaryOperation.Or -> emit.insn(Instruction.OrInt)
            BinaryOperation.Xor -> emit.insn(Instruction.XorInt)
            BinaryOperation.Shl -> emit.insn(Instruction.ShlInt)
            BinaryOperation.ShrS -> emit.insn(Instruction.ShrInt)
            BinaryOperation.ShrU -> emit.insn(Instruction.UshrInt)
            else -> unsupported(form)
        }
        NumberType.I64 -> when (form.operation) {
            BinaryOperation.Add -> emit.insn(Instruction.AddLong)
            BinaryOperation.Sub -> emit.insn(Instruction.SubLong)
            BinaryOperation.Mul -> emit.insn(Instruction.MulLong)
            BinaryOperation.And -> emit.insn(Instruction.AndLong)
            BinaryOperation.Or -> emit.insn(Instruction.OrLong)
            BinaryOperation.Xor -> emit.insn(Instruction.XorLong)
            BinaryOperation.Shl -> emit.insn(Instruction.ShlLong)
            BinaryOperation.ShrS -> emit.insn(Instruction.ShrLong)
            BinaryOperation.ShrU -> emit.insn(Instruction.UshrLong)
            else -> unsupported(form)
        }
        NumberType.F32 -> when (form.operation) {
            BinaryOperation.Add -> emit.insn(Instruction.AddFloat)
            BinaryOperation.Sub -> emit.insn(Instruction.SubFloat)
            BinaryOperation.Mul -> emit.insn(Instruction.MulFloat)
            BinaryOperation.Div -> emit.insn(Instruction.DivFloat)
            BinaryOperation.Min -> emit.invokeStatic(MATH_MIN_FLOAT)
            BinaryOperation.Max -> emit.invokeStatic(MATH_MAX_FLOAT)
            BinaryOperation.Copysign -> copySignFloat()
            else -> unsupported(form)
        }
        NumberType.F64 -> when (form.operation) {
            BinaryOperation.Add -> emit.insn(Instruction.AddDouble)
            BinaryOperation.Sub -> emit.insn(Instruction.SubDouble)
            BinaryOperation.Mul -> emit.insn(Instruction.MulDouble)
            BinaryOperation.Div -> emit.insn(Instruction.DivDouble)
            BinaryOperation.Min -> emit.invokeStatic(MATH_MIN_DOUBLE)
            BinaryOperation.Max -> emit.invokeStatic(MATH_MAX_DOUBLE)
            BinaryOperation.Copysign -> copySignDouble()
            else -> unsupported(form)
        }
        else -> unsupported(form)
    }
    store(type, form.destination)
}

private fun NumericForm.Binary.constantDivisor(): Long? {
    return (right as? Operand.Immediate)?.bits?.let { bits -> if (type == NumberType.I64) bits else bits.toInt().toLong() }
}

private fun LowerContext.divide(
    form: NumericForm.Binary,
    divisor: Long?,
) {

    val operation = form.operation
    val type = form.type
    val wide = type == NumberType.I64

    if (divisor == null) {
        trapOnZeroDivisor(type, form.right)
    }
    if (operation == BinaryOperation.DivS && (divisor == null || divisor == -1L)) {
        trapOnDivisionOverflow(form, divisor)
    }
    if (!wide && operation == BinaryOperation.RemU) {
        unsignedIntRemainder(form)
        return
    }

    push(type, form.left)
    push(type, form.right)
    when (operation) {
        BinaryOperation.DivS -> emit.insn(if (wide) Instruction.DivLong else Instruction.DivInt)
        BinaryOperation.RemS -> emit.insn(if (wide) Instruction.RemLong else Instruction.RemInt)
        BinaryOperation.DivU -> emit.invokeStatic(if (wide) LONG_DIVIDE_UNSIGNED else INT_DIVIDE_UNSIGNED)
        else -> emit.invokeStatic(LONG_REMAINDER_UNSIGNED)
    }
    store(type, form.destination)
}

private fun LowerContext.trapOnZeroDivisor(
    type: NumberType,
    divisor: Operand,
) {
    push(type, divisor)
    if (type == NumberType.I64) {
        emit.long(0L)
        emit.insn(Instruction.CompareLong)
    }
    emit.branch(Condition.Zero, trapLabel(DIVIDE_BY_ZERO))
}

private fun LowerContext.trapOnDivisionOverflow(
    form: NumericForm.Binary,
    divisor: Long?,
) {

    val type = form.type
    val wide = type == NumberType.I64
    val proceed = emit.label()

    if (divisor == null) {
        push(type, form.right)
        if (wide) {
            emit.long(-1L)
            emit.insn(Instruction.CompareLong)
            emit.branch(Condition.NotZero, proceed)
        } else {
            emit.int(-1)
            emit.branch(Condition.IntNotEqual, proceed)
        }
    }

    push(type, form.left)
    if (wide) {
        emit.long(Long.MIN_VALUE)
        emit.insn(Instruction.CompareLong)
        emit.branch(Condition.Zero, trapLabel(INTEGER_OVERFLOW))
    } else {
        emit.int(Int.MIN_VALUE)
        emit.branch(Condition.IntEqual, trapLabel(INTEGER_OVERFLOW))
    }

    if (divisor == null) {
        emit.place(proceed)
    }
}

private fun LowerContext.unsignedIntRemainder(form: NumericForm.Binary) {

    pushInt(form.left)
    emit.insn(Instruction.IntToLong)
    emit.long(UNSIGNED_INT_MASK)
    emit.insn(Instruction.AndLong)

    pushInt(form.right)
    emit.insn(Instruction.IntToLong)
    emit.long(UNSIGNED_INT_MASK)
    emit.insn(Instruction.AndLong)

    emit.insn(Instruction.RemLong)
    emit.insn(Instruction.LongToInt)
    storeInt(form.destination)
}

private fun LowerContext.rotate(form: NumericForm.Binary) {

    val operation = form.operation
    val type = form.type
    val wide = type == NumberType.I64
    val bits = if (wide) Long.SIZE_BITS else Int.SIZE_BITS
    val first = if (operation == BinaryOperation.Rotl) shiftLeft(wide) else unsignedShiftRight(wide)
    val second = if (operation == BinaryOperation.Rotl) unsignedShiftRight(wide) else shiftLeft(wide)

    val count = form.right
    if (count is Operand.Immediate) {
        val amount = count.bits.mod(bits)
        push(type, form.left)
        if (amount != 0) {
            emit.int(amount)
            emit.insn(first)
            push(type, form.left)
            emit.int(bits - amount)
            emit.insn(second)
            emit.insn(if (wide) Instruction.OrLong else Instruction.OrInt)
        }
    } else {
        push(type, form.left)
        pushInt(count)
        emit.insn(first)
        push(type, form.left)
        pushInt(count)
        emit.insn(Instruction.NegInt)
        emit.insn(second)
        emit.insn(if (wide) Instruction.OrLong else Instruction.OrInt)
    }

    store(type, form.destination)
}

private fun shiftLeft(wide: Boolean): Instruction {
    return if (wide) Instruction.ShlLong else Instruction.ShlInt
}

private fun unsignedShiftRight(wide: Boolean): Instruction {
    return if (wide) Instruction.UshrLong else Instruction.UshrInt
}

private fun LowerContext.copySignFloat() {
    emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
    emit.int(Int.MIN_VALUE)
    emit.insn(Instruction.AndInt)
    emit.insn(Instruction.Swap)
    emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
    emit.int(Int.MAX_VALUE)
    emit.insn(Instruction.AndInt)
    emit.insn(Instruction.OrInt)
    emit.invokeStatic(INT_BITS_TO_FLOAT)
}

private fun LowerContext.copySignDouble() {
    emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    emit.long(Long.MIN_VALUE)
    emit.insn(Instruction.AndLong)
    emit.store(LocalKind.Long, locals.scratchLong(0))
    emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    emit.long(Long.MAX_VALUE)
    emit.insn(Instruction.AndLong)
    emit.load(LocalKind.Long, locals.scratchLong(0))
    emit.insn(Instruction.OrLong)
    emit.invokeStatic(LONG_BITS_TO_DOUBLE)
}

private const val UNSIGNED_INT_MASK = 0xFFFF_FFFFL

private fun BinaryOperation.takesIntCount(): Boolean {
    return this == BinaryOperation.Shl || this == BinaryOperation.ShrS || this == BinaryOperation.ShrU
}

private fun LowerContext.compare(form: NumericForm.Compare) {
    booleanResult(form.destination) { holds ->
        branchCompare(form.type, form.comparison, form.left, form.right, holds, negated = false)
    }
}

private fun LowerContext.wide(
    form: NumericForm.Wide,
) {
    val a = locals.scratchLong(0)
    val b = locals.scratchLong(1)
    val c = locals.scratchLong(2)
    val d = locals.scratchLong(3)
    when (form.operation) {
        WideOperation.Add128, WideOperation.Sub128 -> {
            val add = form.operation == WideOperation.Add128
            pushLong(form.operands[0])
            emit.store(LocalKind.Long, a)
            pushLong(form.operands[2])
            emit.store(LocalKind.Long, b)
            pushLong(form.operands[1])
            pushLong(form.operands[3])
            emit.insn(if (add) Instruction.AddLong else Instruction.SubLong)
            emit.store(LocalKind.Long, c)
            emit.load(LocalKind.Long, a)
            emit.load(LocalKind.Long, b)
            emit.insn(if (add) Instruction.AddLong else Instruction.SubLong)
            emit.store(LocalKind.Long, d)
            emit.load(LocalKind.Long, c)
            if (add) {
                flippedLong { emit.load(LocalKind.Long, d) }
                flippedLong { emit.load(LocalKind.Long, a) }
            } else {
                flippedLong { emit.load(LocalKind.Long, a) }
                flippedLong { emit.load(LocalKind.Long, b) }
            }
            emit.insn(Instruction.CompareLong)
            emit.int(31)
            emit.insn(Instruction.UshrInt)
            emit.insn(Instruction.IntToLong)
            emit.insn(if (add) Instruction.AddLong else Instruction.SubLong)
            emit.store(LocalKind.Long, c)
            emit.load(LocalKind.Long, d)
            storeLong(form.low)
            emit.load(LocalKind.Long, c)
            storeLong(form.high)
        }
        WideOperation.MulWideS, WideOperation.MulWideU -> {
            pushLong(form.operands[0])
            emit.store(LocalKind.Long, a)
            pushLong(form.operands[1])
            emit.store(LocalKind.Long, b)
            emit.load(LocalKind.Long, a)
            emit.load(LocalKind.Long, b)
            emit.invokeStatic(if (form.operation == WideOperation.MulWideS) I64_MUL_WIDE_HIGH_S else I64_MUL_WIDE_HIGH_U)
            emit.store(LocalKind.Long, c)
            emit.load(LocalKind.Long, a)
            emit.load(LocalKind.Long, b)
            emit.insn(Instruction.MulLong)
            storeLong(form.low)
            emit.load(LocalKind.Long, c)
            storeLong(form.high)
        }
    }
}

internal fun unsupported(
    form: Any,
): Nothing = throw Unsupported("${form::class.simpleName}")
