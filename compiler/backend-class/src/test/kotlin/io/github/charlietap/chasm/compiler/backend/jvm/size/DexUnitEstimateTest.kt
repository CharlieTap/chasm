package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.jvm.ProbeMethod
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.labelTable
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.LocalKind
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DexUnitEstimateTest {

    private val estimate = DexUnitSizeCounter()

    @Test
    fun `each instruction counts the DEX units it becomes`() {

        val rows = listOf(
            Row("iconst_m1", 1) { int(-1) },
            Row("iconst_5", 1) { int(5) },
            Row("aconst_null", 1) { insn(Instruction.PushNull) },
            Row("lconst_1", 2) { long(1L) },
            Row("fconst_2", 3) { float(2f.toRawBits()) },
            Row("dconst_1", 5) { double(1.0.toRawBits()) },
            Row("bipush -8", 1) { int(-8) },
            Row("bipush 7", 1) { int(7) },
            Row("bipush 8", 2) { int(8) },
            Row("sipush 32767", 2) { int(32_767) },
            Row("ldc 32768", 3) { int(32_768) },
            Row("bipush -9", 2) { int(-9) },
            Row("ldc 32767L", 2) { long(32_767L) },
            Row("ldc 32768L", 3) { long(32_768L) },
            Row("ldc 2^31", 5) { long(1L shl 31) },
            Row("ldc float", 3) { float(1.5f.toRawBits()) },
            Row("ldc double", 5) { double(1.5.toRawBits()) },
            Row("ldc string", 2) { string("text") },
            Row("invoke returning void", 3) { invokeStatic(MethodRef(PROBE, "call", listOf("I", "J"), "V")) },
            Row("invoke returning int", 4) { invokeVirtual(MethodRef(PROBE, "call", emptyList(), "I")) },
            Row("tableswitch with 3 cases", 13) {
                val target = label()
                tableSwitch(0, target, labelTable(3) { target })
            },
            Row("lookupswitch with 3 cases", 17) {
                val target = label()
                lookupSwitch(target, intArrayOf(1, 10, 100), labelTable(3) { target })
            },
            Row("iinc", 2) { increment(1, 1) },
            Row("ifeq", 2) { branch(Condition.Zero, label()) },
            Row("if_acmpne", 2) { branch(Condition.DifferentReference, label()) },
            Row("ifnull", 2) { branch(Condition.Null, label()) },
            Row("ifnonnull", 2) { branch(Condition.NotNull, label()) },
            Row("goto", 1) { goto(label()) },
            Row("ireturn", 1) { returnValue(LocalKind.Int) },
            Row("return", 1) { returnVoid() },
            Row("getstatic", 2) { getStatic(RuntimeField(PROBE, "field", "I")) },
            Row("putfield", 2) { putField(RuntimeField(PROBE, "field", "I")) },
            Row("iaload", 2) { insn(Instruction.ArrayLoadInt) },
            Row("sastore", 2) { insn(Instruction.ArrayStoreShort) },
            Row("ineg", 1) { insn(Instruction.NegInt) },
            Row("dneg", 1) { insn(Instruction.NegDouble) },
            Row("iadd", 2) { insn(Instruction.AddInt) },
            Row("lxor", 2) { insn(Instruction.XorLong) },
            Row("i2l", 1) { insn(Instruction.IntToLong) },
            Row("i2s", 1) { insn(Instruction.IntToShort) },
            Row("lcmp", 2) { insn(Instruction.CompareLong) },
            Row("dcmpg", 2) { insn(Instruction.CompareDoubleGreater) },
            Row("new", 2) { new(PROBE) },
            Row("newarray", 2) { newArray(JvmType.Int) },
            Row("anewarray", 2) { newArray(PROBE) },
            Row("checkcast", 2) { checkCast(PROBE) },
            Row("instanceof", 2) { instanceOf(PROBE) },
            Row("athrow", 1) { throwValue() },
            Row("arraylength", 1) { insn(Instruction.ArrayLength) },
        )

        rows.forEach { row -> assertEquals(row.units, ProbeMethod().emit.apply(row.emit).dexUnits, row.name) }
    }

    @Test
    fun `loads, stores and stack shuffles count nothing`() {

        val emit = ProbeMethod().emit
        emit.load(LocalKind.Int, 0)
        emit.load(LocalKind.Reference, 1)
        emit.store(LocalKind.Int, 2)
        emit.store(LocalKind.Reference, 3)
        emit.insn(Instruction.Dup)
        emit.insn(Instruction.Dup2X2)
        emit.insn(Instruction.Swap)
        emit.insn(Instruction.Pop)
        emit.insn(Instruction.Pop2)
        emit.insn(Instruction.Nop)

        assertEquals(0, emit.dexUnits)
    }

    @Test
    fun `a method over the short-branch byte limit is over the unit limit`() {
        assertEquals(estimate.limit, estimate.total(32_767, 0))
        assertTrue(estimate.total(32_768, 0) > estimate.limit)
    }

    @Test
    fun `the size before a position is the size of the instructions emitted before it`() {

        val sizes = emittedSizes(
            listOf(
                { int(1) },
                { invokeStatic(MethodRef(PROBE, "call", listOf("I"), "I")) },
                { returnValue(LocalKind.Int) },
            ),
        )

        assertContentEquals(intArrayOf(0, 1, 5), sizes)
    }

    @Test
    fun `the size before a position counts bytes where they outweigh the instructions`() {

        val sizes = emittedSizes(
            listOf(
                {
                    repeat(1_000) {
                        load(LocalKind.Int, 1)
                        insn(Instruction.Pop)
                    }
                },
                {
                    int(0)
                    returnValue(LocalKind.Int)
                },
            ),
        )

        assertContentEquals(intArrayOf(0, 315), sizes)
    }

    private fun emittedSizes(positions: List<Emitter.() -> Unit>): IntArray {

        val emit = ProbeMethod().emit
        val sizes = IntArray(positions.size)
        positions.forEachIndexed { position, instructions ->
            sizes[position] = estimate.total(emit.codeBytes, emit.dexUnits)
            emit.instructions()
        }

        return sizes
    }

    private class Row(
        val name: String,
        val units: Int,
        val emit: Emitter.() -> Unit,
    )

    private companion object {
        const val PROBE = "LProbe;"
    }
}
