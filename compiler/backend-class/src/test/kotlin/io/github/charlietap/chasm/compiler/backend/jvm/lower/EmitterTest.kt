package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.jvm.ProbeMethod
import io.github.charlietap.chasm.compiler.backend.jvm.size.TERMINATOR_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.intUnits
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.LocalKind
import kotlin.test.Test
import kotlin.test.assertEquals

class EmitterTest {

    @Test
    fun `an integer beyond the short range is pushed from the constant pool`() {

        val probe = ProbeMethod()

        probe.emit.int(BEYOND_SHORT)
        val pushed = probe.emit.codeBytes
        probe.emit.returnValue(LocalKind.Int)

        assertEquals(LDC_W_BYTES, pushed)
        assertEquals(intUnits(BEYOND_SHORT) + TERMINATOR_UNITS, probe.emit.dexUnits)
        assertEquals(BEYOND_SHORT, probe.load().invoke(null))
    }

    @Test
    fun `an integer within the short range is pushed as an operand`() {

        val probe = ProbeMethod()

        probe.emit.int(Short.MAX_VALUE.toInt())
        val pushed = probe.emit.codeBytes
        probe.emit.returnValue(LocalKind.Int)

        assertEquals(SIPUSH_BYTES, pushed)
        assertEquals(intUnits(Short.MAX_VALUE.toInt()) + TERMINATOR_UNITS, probe.emit.dexUnits)
        assertEquals(Short.MAX_VALUE.toInt(), probe.load().invoke(null))
    }

    @Test
    fun `a patched integer is returned with the patched value and counted at its size`() {

        val probe = ProbeMethod()

        val patch = probe.emit.patchableInt(BEYOND_SHORT)
        probe.emit.returnValue(LocalKind.Int)
        probe.emit.patchInt(patch, BEYOND_SHORT, SMALL)

        assertEquals(SIPUSH_BYTES + 1, probe.emit.codeBytes)
        assertEquals(intUnits(SMALL) + TERMINATOR_UNITS, probe.emit.dexUnits)
        assertEquals(SMALL, probe.load().invoke(null))
    }

    @Test
    fun `typed emission counts the DEX units of the instructions it writes`() {

        val probe = ProbeMethod()
        val emitter = probe.emit
        val target = emitter.label()
        val effect = MethodRef(OWNER, "effect", listOf("I"), "V")
        val result = MethodRef(OWNER, "result", listOf("J", "D"), "Ljava/lang/Object;")
        val counter = RuntimeField(OWNER, "counter", "I")
        val targets = labelTable(3) { target }

        listOf(-1, 5, 100, -129, Short.MAX_VALUE.toInt(), BEYOND_SHORT).forEach(emitter::int)
        listOf(0L, 1L, 7L, 40_000L, Long.MAX_VALUE).forEach(emitter::long)
        listOf(0f, 1f, 2f, 3.5f, Float.NaN).forEach { value -> emitter.float(value.toRawBits()) }
        listOf(0.0, 1.0, 3.5, Double.NaN).forEach { value -> emitter.double(value.toRawBits()) }
        emitter.string("text")
        listOf(0, 3, 4, 255, 256).forEach { local ->
            emitter.load(LocalKind.Int, local)
            emitter.store(LocalKind.Int, local)
        }
        emitter.load(LocalKind.Double, 6)
        emitter.store(LocalKind.Reference, 8)
        emitter.insn(Instruction.AddInt)
        emitter.invokeStatic(effect)
        emitter.invokeVirtual(result)
        emitter.invokeInterface(MethodRef(INTERFACE, "effect", listOf("I"), "V"))
        emitter.invokeSpecial(result)
        emitter.getField(counter)
        emitter.putField(counter)
        emitter.getStatic(RuntimeField(OWNER, "shared", "J"))
        emitter.checkCast(OWNER)
        emitter.instanceOf(OWNER)
        emitter.new(OWNER)
        emitter.newLongArray()
        emitter.newArray(JvmType.Int)
        emitter.newObjectArray()
        emitter.goto(target)
        emitter.branch(Condition.Zero, target)
        emitter.branch(Condition.IntNotGreater, target)
        emitter.tableSwitch(0, target, targets)
        emitter.lookupSwitch(target, intArrayOf(1, 9), labelTable(2) { target })
        val patch = emitter.patchableInt(BEYOND_SHORT)
        emitter.increment(2, 1)
        emitter.increment(300, 1)
        emitter.int(BEYOND_SHORT)
        emitter.insn(Instruction.SubInt)
        emitter.returnValue(LocalKind.Long)
        emitter.returnVoid()
        emitter.throwValue()
        emitter.placeWithoutFrame(target)
        emitter.returnVoid()
        emitter.patchInt(patch, BEYOND_SHORT, PATCHED_SHORT)

        val dexUnits = emitter.dexUnits

        assertEquals(probe.measured().instructionUnits, dexUnits)
    }

    private companion object {
        const val BEYOND_SHORT = 40_000
        const val SMALL = 6
        const val PATCHED_SHORT = 300
        const val LDC_W_BYTES = 3
        const val SIPUSH_BYTES = 3
        const val OWNER = "Lexample/Owner;"
        const val INTERFACE = "Lexample/Contract;"
    }
}
