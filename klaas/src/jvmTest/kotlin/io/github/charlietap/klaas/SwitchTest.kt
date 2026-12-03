package io.github.charlietap.klaas

import app.cash.burst.Burst
import kotlin.test.Test
import kotlin.test.assertEquals

enum class SwitchKind(
    val fixedBytes: Int,
    val bytesPerTarget: Int,
) {
    Table(12, 4),
    Lookup(8, 8),
}

@Burst
class SwitchTest {

    enum class Shape(
        val kind: SwitchKind,
        val keys: IntArray,
        val missing: Int,
        val leadingNops: Int,
        val padding: Int,
        val distance: Int = 0,
    ) {
        TABLE_PADDED_BY_TWO(SwitchKind.Table, intArrayOf(0, 1, 2), 3, leadingNops = 0, padding = 2),
        TABLE_PADDED_BY_ONE(SwitchKind.Table, intArrayOf(0, 1, 2), 3, leadingNops = 1, padding = 1),
        TABLE_UNPADDED(SwitchKind.Table, intArrayOf(0, 1, 2), 3, leadingNops = 2, padding = 0),
        TABLE_PADDED_BY_THREE(SwitchKind.Table, intArrayOf(0, 1, 2), 3, leadingNops = 3, padding = 3),
        TABLE_FROM_A_NEGATIVE_KEY(SwitchKind.Table, intArrayOf(-2, -1, 0), 1, leadingNops = 0, padding = 2),
        TABLE_WITH_ONE_TARGET(SwitchKind.Table, intArrayOf(7), 8, leadingNops = 0, padding = 2),
        TABLE_ENDING_AT_THE_LARGEST_KEY(SwitchKind.Table, intArrayOf(Int.MAX_VALUE - 1, Int.MAX_VALUE), Int.MIN_VALUE, leadingNops = 0, padding = 2),
        TABLE_FURTHER_THAN_A_BRANCH(SwitchKind.Table, intArrayOf(0), 5, leadingNops = 0, padding = 2, distance = 40_000),
        LOOKUP_PADDED_BY_TWO(SwitchKind.Lookup, intArrayOf(-5, 10, 1000), 11, leadingNops = 0, padding = 2),
        LOOKUP_PADDED_BY_ONE(SwitchKind.Lookup, intArrayOf(-5, 10, 1000), 11, leadingNops = 1, padding = 1),
        LOOKUP_UNPADDED(SwitchKind.Lookup, intArrayOf(-5, 10, 1000), 11, leadingNops = 2, padding = 0),
        LOOKUP_PADDED_BY_THREE(SwitchKind.Lookup, intArrayOf(-5, 10, 1000), 11, leadingNops = 3, padding = 3),
        LOOKUP_AT_THE_INT_EXTREMES(SwitchKind.Lookup, intArrayOf(Int.MIN_VALUE, 0, Int.MAX_VALUE), 1, leadingNops = 0, padding = 2),
        LOOKUP_WITH_ONE_KEY(SwitchKind.Lookup, intArrayOf(42), 0, leadingNops = 0, padding = 2),
        LOOKUP_WITHOUT_KEYS(SwitchKind.Lookup, intArrayOf(), 5, leadingNops = 0, padding = 2),
        LOOKUP_FURTHER_THAN_A_BRANCH(SwitchKind.Lookup, intArrayOf(0), 5, leadingNops = 0, padding = 2, distance = 40_000),
    }

    @Test
    fun `a switch is padded to its alignment and picks the target of each key and the default otherwise`(
        case: Shape,
    ) {

        val klass = Klaas().beginClass(OWNER)
        val code = klass.beginStaticMethod(JvmMethod(OWNER, "pick", JvmType.Int, JvmType.Int))
        val default = code.label()
        val targets = labels(code, case.keys.size)

        repeat(case.leadingNops) { _ -> code.instruction(Instruction.Nop) }
        code.load(LocalKind.Int, 0)
        when (case.kind) {
            SwitchKind.Table -> {
                code.tableSwitch(case.keys.first(), default, targets)
            }
            SwitchKind.Lookup -> {
                code.lookupSwitch(default, case.keys, targets)
            }
        }
        val switchBytes = 1 + case.padding + case.kind.fixedBytes + case.kind.bytesPerTarget * case.keys.size
        assertEquals(case.leadingNops + 1 + switchBytes, code.codeBytes)

        code.bind(default)
        code.frame(code.parameters)
        while (code.codeBytes < case.distance) {
            code.instruction(Instruction.Nop)
        }
        code.const(0)
        code.returnValue(LocalKind.Int)
        for (index in case.keys.indices) {
            code.bind(targets[index])
            code.frame(code.parameters)
            code.const(index + 1)
            code.returnValue(LocalKind.Int)
        }
        code.finish()

        val bytes = klass.finish()
        for (index in case.keys.indices) {
            assertEquals(index + 1, call(bytes, "pick", case.keys[index]))
        }
        assertEquals(0, call(bytes, "pick", case.missing))
    }
}
