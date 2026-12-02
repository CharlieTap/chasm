package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.jvm.size.dexUnitsOf
import io.github.charlietap.chasm.compiler.backend.jvm.size.maximumLength
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EmitterTest {

    @Test
    fun `an integer beyond the short range is pushed from the constant pool`() {

        val method = MethodNode()

        Emitter(method).int(BEYOND_SHORT)

        assertEquals(BEYOND_SHORT, assertIs<LdcInsnNode>(method.instructions.last).cst)
    }

    @Test
    fun `an integer within the short range is pushed as an operand`() {

        val method = MethodNode()

        Emitter(method).int(Short.MAX_VALUE.toInt())

        val push = assertIs<IntInsnNode>(method.instructions.last)
        assertEquals(Opcodes.SIPUSH, push.opcode)
    }

    @Test
    fun `typed emission estimates the same sizes as measuring the emitted instructions`() {

        val method = MethodNode()
        val emitter = Emitter(method)
        val target = emitter.label()
        val effect = MethodRef(OWNER, "effect", listOf("I"), "V")
        val result = MethodRef(OWNER, "result", listOf("J", "D"), "Ljava/lang/Object;")
        val counter = RuntimeField(OWNER, "counter", "I")

        listOf(-1, 5, 100, -129, Short.MAX_VALUE.toInt(), BEYOND_SHORT).forEach(emitter::int)
        listOf(0L, 1L, 7L, 40_000L, Long.MAX_VALUE).forEach(emitter::long)
        listOf(0f, 1f, 2f, 3.5f, Float.NaN).forEach { value -> emitter.float(value.toRawBits()) }
        listOf(0.0, 1.0, 3.5, Double.NaN).forEach { value -> emitter.double(value.toRawBits()) }
        emitter.string("text")
        listOf(0, 3, 4, 255, 256).forEach { local ->
            emitter.load(Opcodes.ILOAD, local)
            emitter.store(Opcodes.ISTORE, local)
        }
        emitter.insn(Opcodes.IADD)
        emitter.insn(Opcodes.DCONST_1)
        emitter.invokeStatic(effect)
        emitter.invokeVirtual(result)
        emitter.invokeInterface(effect)
        emitter.invokeSpecial(result)
        emitter.getField(counter)
        emitter.putField(counter)
        emitter.getStatic(OWNER, "shared", "J")
        emitter.putStatic(OWNER, "shared", "J")
        emitter.type(Opcodes.CHECKCAST, OWNER)
        emitter.newLongArray()
        emitter.newObjectArray()
        emitter.jump(Opcodes.GOTO, target)
        emitter.jump(Opcodes.IFEQ, target)
        emitter.tableSwitch(0, target, arrayOf(target, target, target))
        emitter.lookupSwitch(target, intArrayOf(1, 9), arrayOf(target, target))
        emitter.patchableInt(BEYOND_SHORT)
        emitter.visit {
            visitIincInsn(2, 1)
            emitter.int(BEYOND_SHORT)
            visitInsn(Opcodes.ISUB)
        }
        emitter.place(target)

        var bytes = 0
        var dexUnits = 0
        method.instructions.forEach { instruction ->
            bytes += maximumLength(instruction)
            dexUnits += dexUnitsOf(instruction)
        }

        assertEquals(bytes, emitter.size.bytes)
        assertEquals(dexUnits, emitter.size.dexUnits)
    }

    private companion object {
        const val BEYOND_SHORT = 40_000
        const val OWNER = "Lexample/Owner;"
    }
}
