package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.finishLocals
import io.github.charlietap.chasm.compiler.backend.jvm.lower.initializeScratch
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.FrameTypes
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DeadStoresTest {

    @Test
    fun `stores to locals of every width that are never read are removed and typed top in the frame`() {

        val lowered = lowered(listOf("I"), "I", 1, listOf(FrameLocal.Int32, FrameLocal.Int32, FrameLocal.Int64, FrameLocal.Float32, FrameLocal.Float64, FrameLocal.Int32)) {
            int(9)
            store(LocalKind.Int, 0)
            int(1)
            store(LocalKind.Int, 1)
            long(2L)
            store(LocalKind.Long, 2)
            float(3f.toRawBits())
            store(LocalKind.Float, 4)
            double(4.0.toRawBits())
            store(LocalKind.Double, 5)
            int(5)
            store(LocalKind.Int, 7)
            place(label())
            load(LocalKind.Int, 1)
            load(LocalKind.Int, 7)
            insn(Instruction.AddInt)
            returnValue(LocalKind.Int)
        }

        assertEquals(listOf(0, 1, 7), stores(lowered.method))
        assertEquals(LDC2_BYTES + 1 + LDC_W_BYTES + INDEXED_STORE_BYTES + LDC2_BYTES + INDEXED_STORE_BYTES, lowered.removed)
        assertEquals(listOf<Any>(Opcodes.INTEGER, Opcodes.INTEGER, Opcodes.TOP, Opcodes.TOP, Opcodes.TOP, Opcodes.TOP, Opcodes.TOP, Opcodes.INTEGER), frame(lowered.method))
        assertEquals(6, lowered.run(0))
    }

    @Test
    fun `a duplicated value stored to an unread local loses the duplicate and keeps the original`() {

        val lowered = lowered(emptyList(), "J", 0, listOf(FrameLocal.Int64, FrameLocal.Int64, FrameLocal.Int32, FrameLocal.Int32)) {
            long(7L)
            insn(Instruction.Dup2)
            store(LocalKind.Long, 2)
            store(LocalKind.Long, 0)
            int(3)
            insn(Instruction.Dup)
            store(LocalKind.Int, 5)
            store(LocalKind.Int, 4)
            place(label())
            load(LocalKind.Long, 0)
            load(LocalKind.Int, 4)
            insn(Instruction.IntToLong)
            insn(Instruction.AddLong)
            returnValue(LocalKind.Long)
        }

        assertEquals(listOf(0, 4), stores(lowered.method))
        assertEquals(emptyList(), lowered.method.instructions.filter { instruction -> instruction.opcode == Opcodes.DUP || instruction.opcode == Opcodes.DUP2 })
        assertEquals(1 + 1 + 1 + INDEXED_STORE_BYTES, lowered.removed)
        assertEquals(listOf<Any>(Opcodes.LONG, Opcodes.TOP, Opcodes.TOP, Opcodes.INTEGER), frame(lowered.method))
        assertEquals(10L, lowered.run())
    }

    @Test
    fun `a bit cast stored to an unread local is removed with the load it converts`() {

        val lowered = lowered(emptyList(), "J", 0, listOf(FrameLocal.Int32, FrameLocal.Float32, FrameLocal.Int64, FrameLocal.Float64)) {
            int(5)
            store(LocalKind.Int, 0)
            load(LocalKind.Int, 0)
            invokeStatic(INT_BITS_TO_FLOAT)
            store(LocalKind.Float, 1)
            long(9L)
            store(LocalKind.Long, 2)
            load(LocalKind.Long, 2)
            invokeStatic(LONG_BITS_TO_DOUBLE)
            store(LocalKind.Double, 4)
            load(LocalKind.Long, 2)
            insn(Instruction.LongToInt)
            invokeStatic(INT_BITS_TO_FLOAT)
            store(LocalKind.Float, 1)
            place(label())
            load(LocalKind.Int, 0)
            insn(Instruction.IntToLong)
            load(LocalKind.Long, 2)
            insn(Instruction.AddLong)
            returnValue(LocalKind.Long)
        }

        assertEquals(listOf(0, 2), stores(lowered.method))
        assertEquals(emptyList(), lowered.method.instructions.filter { instruction -> instruction.opcode == Opcodes.INVOKESTATIC || instruction.opcode == Opcodes.L2I })
        assertEquals((1 + INVOKE_BYTES + 1) + (1 + INVOKE_BYTES + INDEXED_STORE_BYTES) + (1 + 1 + INVOKE_BYTES + 1), lowered.removed)
        assertEquals(listOf<Any>(Opcodes.INTEGER, Opcodes.TOP, Opcodes.LONG), frame(lowered.method))
        assertEquals(14L, lowered.run())
    }

    @Test
    fun `a value from a call stored to an unread local keeps the call and the store`() {

        val lowered = lowered(emptyList(), "J", 0, listOf(FrameLocal.Int64)) {
            invokeStatic(NANO_TIME)
            store(LocalKind.Long, 0)
            place(label())
            long(1L)
            returnValue(LocalKind.Long)
        }

        assertEquals(listOf(0), stores(lowered.method))
        assertEquals(0, lowered.removed)
        assertEquals(listOf<Any>(Opcodes.LONG), frame(lowered.method))
        assertEquals(1L, lowered.run())
    }

    @Test
    fun `a bit cast of a constant is not removed`() {

        val lowered = lowered(emptyList(), "J", 0, listOf(FrameLocal.Float32)) {
            int(5)
            invokeStatic(INT_BITS_TO_FLOAT)
            store(LocalKind.Float, 0)
            place(label())
            long(2L)
            returnValue(LocalKind.Long)
        }

        assertEquals(listOf(0), stores(lowered.method))
        assertEquals(1, lowered.method.instructions.count { instruction -> instruction.opcode == Opcodes.INVOKESTATIC })
        assertEquals(0, lowered.removed)
        assertEquals(listOf<Any>(Opcodes.FLOAT), frame(lowered.method))
        assertEquals(2L, lowered.run())
    }

    @Test
    fun `two values stored to unread locals in reverse order are both removed`() {

        val lowered = lowered(emptyList(), "I", 0, listOf(FrameLocal.Int32, FrameLocal.Int32)) {
            int(1)
            int(2)
            store(LocalKind.Int, 0)
            store(LocalKind.Int, 1)
            place(label())
            int(3)
            returnValue(LocalKind.Int)
        }

        assertEquals(emptyList(), stores(lowered.method))
        assertEquals(4, lowered.removed)
        assertEquals(3, lowered.run())
    }

    @Test
    fun `a store whose range holds a live store is kept with it`() {

        val lowered = lowered(emptyList(), "I", 0, listOf(FrameLocal.Int32, FrameLocal.Int32)) {
            int(1)
            int(2)
            store(LocalKind.Int, 0)
            store(LocalKind.Int, 1)
            place(label())
            load(LocalKind.Int, 0)
            returnValue(LocalKind.Int)
        }

        assertEquals(listOf(0, 1), stores(lowered.method))
        assertEquals(0, lowered.removed)
        assertEquals(2, lowered.run())
    }

    @Test
    fun `a store that a pending line separates from its value is kept`() {

        val lowered = lowered(emptyList(), "I", 0, listOf(FrameLocal.Int32)) {
            int(1)
            line(LINE)
            store(LocalKind.Int, 0)
            place(label())
            int(3)
            returnValue(LocalKind.Int)
        }

        assertEquals(listOf(0), stores(lowered.method))
        assertEquals(0, lowered.removed)
        assertEquals(LINE, lowered.method.instructions.filterIsInstance<LineNumberNode>().single().line)
        assertEquals(3, lowered.run())
    }

    @Test
    fun `a store that a mark separates from its value is kept`() {

        val lowered = lowered(emptyList(), "I", 0, listOf(FrameLocal.Int32)) {
            int(1)
            mark()
            store(LocalKind.Int, 0)
            place(label())
            int(3)
            returnValue(LocalKind.Int)
        }

        assertEquals(listOf(0), stores(lowered.method))
        assertEquals(0, lowered.removed)
        assertEquals(3, lowered.run())
    }

    @Test
    fun `a dead long before a live reference is two tops`() {

        val scratch = ScratchProbe(OBJECT_TYPE)
        val emit = scratch.emit
        val scratchMark = scratch.context.initializeScratch()
        val wide = scratch.locals.scratchLong(0)
        val reference = scratch.locals.scratchObject
        scratch.holdFrameLocals()
        emit.long(DEAD_LONG)
        emit.store(LocalKind.Long, wide)
        emit.place(emit.label())
        scratch.readFrameLocals()
        emit.load(LocalKind.Reference, reference)
        emit.returnValue(LocalKind.Reference)
        scratch.context.finishLocals(scratchMark)

        val method = scratch.probe.method()

        assertEquals(listOf(reference), stores(method).filter { local -> local >= wide })
        assertEquals(
            listOf<Any>(OBJECT, internalName(CONTEXT_TYPE), Opcodes.INTEGER, LONG_ARRAY, Opcodes.LONG, Opcodes.INTEGER, Opcodes.TOP, Opcodes.TOP, OBJECT),
            frame(method),
        )
        assertEquals(null, scratch.run())
    }

    @Test
    fun `an unread scratch local gets no initialiser`() {

        val scratch = ScratchProbe(OBJECT_TYPE)
        val emit = scratch.emit
        val scratchMark = scratch.context.initializeScratch()
        val unread = scratch.locals.scratchInt
        val reference = scratch.locals.scratchObject
        scratch.holdFrameLocals()
        emit.place(emit.label())
        scratch.readFrameLocals()
        emit.load(LocalKind.Reference, reference)
        emit.returnValue(LocalKind.Reference)
        scratch.context.finishLocals(scratchMark)

        val method = scratch.probe.method()

        assertFalse(unread in stores(method))
        assertEquals(listOf(reference), stores(method).filter { local -> local >= unread })
        assertEquals(
            listOf<Any>(OBJECT, internalName(CONTEXT_TYPE), Opcodes.INTEGER, LONG_ARRAY, Opcodes.LONG, Opcodes.INTEGER, Opcodes.TOP, OBJECT),
            frame(method),
        )
        assertEquals(null, scratch.run())
    }

    private fun lowered(
        parameters: List<String>,
        result: String,
        firstLocalAfterParameters: Int,
        frameLocals: List<FrameLocal>,
        body: Emitter.() -> Unit,
    ): Lowered {

        val probe = ProbeMethod(parameters, result)
        val emit = probe.emit
        emit.body()
        val written = emit.codeBytes
        emit.removeDeadStores(firstLocalAfterParameters)
        emit.finishFrame(frameTypes(emit, frameLocals))
        probe.code.assemble()
        val removed = written - emit.codeBytes

        return Lowered(probe, removed)
    }

    private fun frameTypes(
        emit: Emitter,
        frameLocals: List<FrameLocal>,
    ): FrameTypes {

        val types = ArrayList<FrameType>()
        var live = 0
        var local = 0
        for (entry in frameLocals) {
            if (emit.isDead(local)) {
                repeat(entry.words) { types += FrameType.Top }
            } else {
                types += entry.type
                live = types.size
            }
            local += entry.words
        }

        return FrameTypes().apply { types.take(live).forEach(::add) }
    }

    private fun stores(method: MethodNode): List<Int> {
        return method.instructions.filterIsInstance<VarInsnNode>()
            .filter { instruction -> instruction.opcode in Opcodes.ISTORE..Opcodes.ASTORE }
            .map { instruction -> instruction.`var` }
            .distinct()
    }

    private fun frame(method: MethodNode): List<Any> {
        return method.instructions.filterIsInstance<FrameNode>().first().local
    }

    private class Lowered(
        private val probe: ProbeMethod,
        val removed: Int,
    ) {

        val method: MethodNode = probe.method()

        fun run(vararg arguments: Any): Any? {
            return probe.load().invoke(null, *arguments)
        }
    }

    private enum class FrameLocal(
        val type: FrameType,
        val words: Int,
    ) {
        Int32(FrameType.Int, 1),
        Int64(FrameType.Long, 2),
        Float32(FrameType.Float, 1),
        Float64(FrameType.Double, 2),
    }

    private companion object {
        const val LDC_W_BYTES = 3
        const val LDC2_BYTES = 3
        const val INDEXED_STORE_BYTES = 2
        const val INVOKE_BYTES = 3
        const val DEAD_LONG = 40_000L
        const val LINE = 12
        const val OBJECT = "java/lang/Object"
        const val LONG_ARRAY = "[J"
        val NANO_TIME = MethodRef("Ljava/lang/System;", "nanoTime", emptyList(), "J")
    }
}
