package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.jvm.ScratchProbe
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.VarInsnNode
import kotlin.test.Test
import kotlin.test.assertEquals

class ScratchInitialiserTest {

    @Test
    fun `scratch initialisers run before the body`() {

        val scratch = ScratchProbe(OBJECT_TYPE)
        val emit = scratch.emit
        val scratchMark = scratch.context.initializeScratch()
        val reference = scratch.locals.scratchObject
        scratch.holdFrameLocals()
        emit.place(emit.label())
        scratch.readFrameLocals()
        emit.load(LocalKind.Reference, reference)
        emit.returnValue(LocalKind.Reference)
        scratch.context.finishLocals(scratchMark)

        val code = scratch.probe.method().instructions.filter { instruction -> instruction.opcode >= 0 }

        assertEquals(Opcodes.ACONST_NULL, code[0].opcode)
        assertEquals(Opcodes.ASTORE, code[1].opcode)
        assertEquals(reference, (code[1] as VarInsnNode).`var`)
        assertEquals(null, scratch.run())
    }

    @Test
    fun `a try range ending at the body end survives the initialiser move`() {

        val scratch = ScratchProbe("I")
        val emit = scratch.emit
        val scratchMark = scratch.context.initializeScratch()
        val reference = scratch.locals.scratchObject
        val start = emit.label()
        val end = emit.label()
        val handler = emit.label()
        scratch.holdFrameLocals()
        emit.goto(start)
        emit.place(handler, emit.frameType(THROWABLE))
        emit.store(LocalKind.Reference, reference)
        scratch.readFrameLocals()
        emit.load(LocalKind.Reference, reference)
        emit.insn(Instruction.Pop)
        emit.int(CAUGHT)
        emit.returnValue(LocalKind.Int)
        emit.place(start)
        emit.string(NOT_A_NUMBER)
        emit.invokeStatic(PARSE_INT)
        emit.returnValue(LocalKind.Int)
        emit.placeWithoutFrame(end)
        emit.tryCatch(start, end, handler, null)
        scratch.context.finishLocals(scratchMark)

        val method = scratch.probe.method()
        val code = method.instructions.filter { instruction -> instruction.opcode >= 0 }

        assertEquals(Opcodes.ACONST_NULL, code[0].opcode)
        assertEquals(code.last().next, method.tryCatchBlocks.single().end)
        assertEquals(CAUGHT, scratch.run())
    }

    @Test
    fun `lines and frames keep their places in a method with no scratch initialiser`() {

        val siteRecorder = SiteRecorder()
        val scratch = ScratchProbe("I", siteRecorder)
        val emit = scratch.emit
        val scratchMark = scratch.context.initializeScratch()
        emit.enterSiteScope(FIRST_POSITION)
        emit.int(CAUGHT)
        emit.int(1)
        emit.insn(Instruction.DivInt)
        emit.insn(Instruction.Pop)
        scratch.holdFrameLocals()
        emit.place(emit.label())
        emit.enterSiteScope(LAST_POSITION)
        scratch.readFrameLocals()
        emit.int(CAUGHT)
        emit.int(1)
        emit.insn(Instruction.DivInt)
        emit.returnValue(LocalKind.Int)
        scratch.context.finishLocals(scratchMark)

        val method = scratch.probe.method()
        val lines = method.instructions.filterIsInstance<LineNumberNode>().associate { node -> node.line to firstInstruction(node.start) }

        assertEquals(setOf(1, 2), lines.keys)
        assertEquals(Opcodes.IDIV, lines.getValue(1).opcode)
        assertEquals(Opcodes.IDIV, lines.getValue(2).opcode)
        assertEquals(Opcodes.ALOAD, firstInstruction(method.instructions.filterIsInstance<FrameNode>().single()).opcode)
        assertEquals(listOf(FIRST_POSITION, LAST_POSITION), siteRecorder.sites().positions.toList())
        assertEquals(CAUGHT, scratch.run())
    }

    private fun firstInstruction(node: AbstractInsnNode): AbstractInsnNode {
        var current = node
        while (current.opcode < 0) {
            current = current.next
        }
        return current
    }

    private companion object {
        const val THROWABLE = "Ljava/lang/Throwable;"
        const val NOT_A_NUMBER = "not a number"
        const val CAUGHT = 7
        const val FIRST_POSITION = 3
        const val LAST_POSITION = 9
        val PARSE_INT = MethodRef("Ljava/lang/Integer;", "parseInt", listOf("Ljava/lang/String;"), "I")
    }
}
