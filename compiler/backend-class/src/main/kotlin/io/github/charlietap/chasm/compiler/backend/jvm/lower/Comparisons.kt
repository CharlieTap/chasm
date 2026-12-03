package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.NumericCondition
import io.github.charlietap.chasm.compiler.backend.analysis.form.Comparison
import io.github.charlietap.chasm.compiler.backend.analysis.form.ConditionForm
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.Ordering
import io.github.charlietap.chasm.compiler.backend.analysis.form.form
import io.github.charlietap.chasm.compiler.backend.analysis.form.negatable
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label

internal inline fun LowerContext.flipped(
    push: () -> Unit,
) {
    push()
    emit.int(Int.MIN_VALUE)
    emit.insn(Instruction.AddInt)
}

internal inline fun LowerContext.flippedLong(
    push: () -> Unit,
) {
    push()
    emit.long(Long.MIN_VALUE)
    emit.insn(Instruction.AddLong)
}

internal fun LowerContext.branchCompare(
    type: NumberType,
    comparison: Comparison,
    left: Operand,
    right: Operand,
    target: Label,
    negated: Boolean,
) {
    val ordering = if (negated) comparison.ordering.opposite() else comparison.ordering
    when (type) {
        NumberType.I32 -> branchI32(ordering, comparison.unsigned, left, right, target)
        NumberType.I64 -> {
            if (comparison.unsigned) {
                pushSignFlippedLong(left)
                pushSignFlippedLong(right)
            } else {
                pushLong(left)
                pushLong(right)
            }
            emit.insn(Instruction.CompareLong)
            emit.branch(zeroBranch(ordering), target)
        }
        NumberType.F32, NumberType.F64 -> {
            check(!negated) { "a float comparison cannot be negated" }
            push(type, left)
            push(type, right)
            val greaterOnNaN = ordering == Ordering.Less || ordering == Ordering.LessOrEqual
            emit.insn(
                when {
                    type == NumberType.F32 -> if (greaterOnNaN) Instruction.CompareFloatGreater else Instruction.CompareFloatLess
                    else -> if (greaterOnNaN) Instruction.CompareDoubleGreater else Instruction.CompareDoubleLess
                },
            )
            emit.branch(zeroBranch(ordering), target)
        }
        else -> throw Unsupported("$type comparisons")
    }
}

private fun LowerContext.branchI32(
    ordering: Ordering,
    unsigned: Boolean,
    left: Operand,
    right: Operand,
    target: Label,
) {

    val zeroRight = right.isConstantZero()
    if (zeroRight || left.isConstantZero()) {
        val against = if (zeroRight) ordering else ordering.swapped()
        val value = if (zeroRight) left else right
        branchComparedToZero(against, unsigned, value, target)
        return
    }

    if (unsigned) {
        pushSignFlipped(left)
        pushSignFlipped(right)
    } else {
        pushInt(left)
        pushInt(right)
    }
    emit.branch(intBranch(ordering), target)
}

private fun LowerContext.branchComparedToZero(
    ordering: Ordering,
    unsigned: Boolean,
    value: Operand,
    target: Label,
) {

    if (!unsigned) {
        pushInt(value)
        emit.branch(zeroBranch(ordering), target)
        return
    }

    when (ordering) {
        Ordering.Less -> Unit
        Ordering.Greater, Ordering.NotEqual -> {
            pushInt(value)
            emit.branch(Condition.NotZero, target)
        }
        Ordering.LessOrEqual, Ordering.Equal -> {
            pushInt(value)
            emit.branch(Condition.Zero, target)
        }
        Ordering.GreaterOrEqual -> {
            emit.goto(target)
            emit.place(emit.label())
        }
    }
}

private fun LowerContext.pushSignFlipped(operand: Operand) {
    if (operand is Operand.Immediate) {
        emit.int(operand.bits.toInt() xor Int.MIN_VALUE)
    } else {
        flipped { pushInt(operand) }
    }
}

private fun LowerContext.pushSignFlippedLong(operand: Operand) {
    if (operand is Operand.Immediate) {
        emit.long(operand.bits xor Long.MIN_VALUE)
    } else {
        flippedLong { pushLong(operand) }
    }
}

private fun Operand.isConstantZero(): Boolean {
    return this is Operand.Immediate && bits.toInt() == 0
}

internal fun LowerContext.lowerCondition(
    condition: NumericCondition,
    holds: Boolean,
    target: Label,
) {
    val form = condition.form()
    if (holds || form.negatable) return branchOnCondition(form, target, negated = !holds)
    val taken = emit.label()
    branchOnCondition(form, taken, negated = false)
    emit.goto(target)
    emit.place(taken)
}

private fun LowerContext.branchOnCondition(
    condition: ConditionForm,
    target: Label,
    negated: Boolean,
) {
    when (condition) {
        is ConditionForm.Compare -> branchCompare(condition.type, condition.comparison, condition.left, condition.right, target, negated)
        is ConditionForm.And -> {
            pushInt(condition.left)
            pushInt(condition.right)
            emit.insn(Instruction.AndInt)
            emit.branch(if (negated) Condition.Zero else Condition.NotZero, target)
        }
    }
}

internal fun LowerContext.branchOnNull(
    reference: Operand,
    isNull: Boolean,
    target: Label,
) {
    if (reference is Operand.Immediate) {
        if (isNull) {
            emit.goto(target)
        }
        return
    }
    pushObject(reference)
    emit.branch(if (isNull) Condition.Null else Condition.NotNull, target)
}

internal inline fun LowerContext.booleanResult(
    destination: Int,
    branch: (holds: Label) -> Unit,
) {

    val holds = emit.label()
    val done = emit.label()

    branch(holds)
    emit.int(0)
    emit.goto(done)

    emit.place(holds)
    emit.int(1)

    emit.place(done, FrameType.Int)
    storeInt(destination)
}

internal fun LowerContext.branchOnInt(
    operand: Operand,
    zero: Boolean,
    target: Label,
) {
    pushInt(operand)
    emit.branch(if (zero) Condition.Zero else Condition.NotZero, target)
}

private fun Ordering.opposite(): Ordering = when (this) {
    Ordering.Equal -> Ordering.NotEqual
    Ordering.NotEqual -> Ordering.Equal
    Ordering.Less -> Ordering.GreaterOrEqual
    Ordering.GreaterOrEqual -> Ordering.Less
    Ordering.Greater -> Ordering.LessOrEqual
    Ordering.LessOrEqual -> Ordering.Greater
}

private fun Ordering.swapped(): Ordering {
    return when (this) {
        Ordering.Less -> Ordering.Greater
        Ordering.Greater -> Ordering.Less
        Ordering.LessOrEqual -> Ordering.GreaterOrEqual
        Ordering.GreaterOrEqual -> Ordering.LessOrEqual
        Ordering.Equal, Ordering.NotEqual -> this
    }
}

private fun intBranch(
    ordering: Ordering,
): Condition = when (ordering) {
    Ordering.Equal -> Condition.IntEqual
    Ordering.NotEqual -> Condition.IntNotEqual
    Ordering.Less -> Condition.IntLess
    Ordering.Greater -> Condition.IntGreater
    Ordering.LessOrEqual -> Condition.IntNotGreater
    Ordering.GreaterOrEqual -> Condition.IntNotLess
}

private fun zeroBranch(
    ordering: Ordering,
): Condition = when (ordering) {
    Ordering.Equal -> Condition.Zero
    Ordering.NotEqual -> Condition.NotZero
    Ordering.Less -> Condition.Negative
    Ordering.Greater -> Condition.Positive
    Ordering.LessOrEqual -> Condition.NotPositive
    Ordering.GreaterOrEqual -> Condition.NotNegative
}
