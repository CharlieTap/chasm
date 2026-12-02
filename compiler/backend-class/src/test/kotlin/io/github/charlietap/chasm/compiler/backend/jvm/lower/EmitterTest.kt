package io.github.charlietap.chasm.compiler.backend.jvm.lower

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

    private companion object {
        const val BEYOND_SHORT = 40_000
    }
}
