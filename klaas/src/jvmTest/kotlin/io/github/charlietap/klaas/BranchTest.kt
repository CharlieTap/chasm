package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertEquals

private fun CodeEmitter.compared(
    left: Int,
    right: Int,
) {
    const(left)
    const(right)
}

@Burst
class BranchTest {

    enum class Branch(
        val condition: Condition,
        val push: CodeEmitter.(taken: Boolean) -> Unit,
    ) {
        ZERO(Condition.Zero, { taken -> const(if (taken) 0 else 1) }),
        NOT_ZERO(Condition.NotZero, { taken -> const(if (taken) 1 else 0) }),
        NEGATIVE(Condition.Negative, { taken -> const(if (taken) -1 else 0) }),
        NOT_NEGATIVE(Condition.NotNegative, { taken -> const(if (taken) 0 else -1) }),
        POSITIVE(Condition.Positive, { taken -> const(if (taken) 1 else 0) }),
        NOT_POSITIVE(Condition.NotPositive, { taken -> const(if (taken) 0 else 1) }),
        INT_EQUAL(Condition.IntEqual, { taken -> compared(3, if (taken) 3 else 4) }),
        INT_NOT_EQUAL(Condition.IntNotEqual, { taken -> compared(3, if (taken) 4 else 3) }),
        INT_LESS(Condition.IntLess, { taken -> compared(if (taken) 2 else 3, 3) }),
        INT_NOT_LESS(Condition.IntNotLess, { taken -> compared(if (taken) 3 else 2, 3) }),
        INT_GREATER(Condition.IntGreater, { taken -> compared(if (taken) 4 else 3, 3) }),
        INT_NOT_GREATER(Condition.IntNotGreater, { taken -> compared(if (taken) 3 else 4, 3) }),
        SAME_REFERENCE(Condition.SameReference, { taken ->
            const("a")
            const(if (taken) "a" else "b")
        }),
        DIFFERENT_REFERENCE(Condition.DifferentReference, { taken ->
            const("a")
            const(if (taken) "b" else "a")
        }),
        NULL(Condition.Null, { taken ->
            if (taken) {
                instruction(Instruction.PushNull)
            } else {
                const("a")
            }
        }),
        NOT_NULL(Condition.NotNull, { taken ->
            if (taken) {
                const("a")
            } else {
                instruction(Instruction.PushNull)
            }
        }),
    }

    @Test
    fun `a branch is taken exactly when its condition holds`(
        case: Branch,
    ) {

        val klass = Klaas().beginClass(OWNER)
        for (taken in listOf(true, false)) {
            val code = klass.beginStaticMethod(JvmMethod(OWNER, if (taken) "taken" else "skipped", JvmType.Int))
            val target = code.label()
            case.push(code, taken)
            code.branch(case.condition, target)
            code.const(0)
            code.returnValue(LocalKind.Int)
            code.bind(target)
            code.frame(code.parameters)
            code.const(1)
            code.returnValue(LocalKind.Int)
            code.finish()
        }

        val bytes = klass.finish()
        assertEquals(1, call(bytes, "taken"))
        assertEquals(0, call(bytes, "skipped"))
    }
}
