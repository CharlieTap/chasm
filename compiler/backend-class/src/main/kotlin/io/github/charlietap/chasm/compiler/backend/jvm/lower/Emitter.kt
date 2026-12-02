package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.removeDeadStores
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodNode

internal class Emitter(
    private val visitor: MethodNode,
) {

    private var framed = false

    private var firstFrame: FrameNode? = null

    private var frameLocals: Array<Any> = emptyArray()

    private var codeSinceFrame = true

    fun label(): Label = Label()

    fun place(
        label: Label,
        stack: Any? = null,
    ) {
        visitor.visitLabel(label)
        if (!codeSinceFrame) return
        codeSinceFrame = false
        val stackItems: Array<Any> = if (stack == null) emptyArray() else arrayOf(stack)
        if (!framed) {
            framed = true
            visitor.visitFrame(Opcodes.F_FULL, 0, emptyArray(), stackItems.size, stackItems)
            firstFrame = visitor.instructions.last as FrameNode
        } else if (stack == null) {
            visitor.visitFrame(Opcodes.F_SAME, 0, null, 0, null)
        } else {
            visitor.visitFrame(Opcodes.F_SAME1, 0, null, 1, stackItems)
        }
    }

    fun placeWithoutFrame(label: Label) {
        visitor.visitLabel(label)
    }

    fun patchableInt(value: Int): AbstractInsnNode {
        visitor.visitLdcInsn(value)
        codeSinceFrame = true
        return visitor.instructions.last
    }

    fun patchInt(
        node: AbstractInsnNode,
        value: Int,
    ) {
        val replacement = when (value) {
            in -1..5 -> InsnNode(Opcodes.ICONST_0 + value)
            in Byte.MIN_VALUE..Byte.MAX_VALUE -> IntInsnNode(Opcodes.BIPUSH, value)
            in Short.MIN_VALUE..Short.MAX_VALUE -> IntInsnNode(Opcodes.SIPUSH, value)
            else -> LdcInsnNode(value)
        }
        visitor.instructions.set(node, replacement)
    }

    fun spliceAfter(
        marker: Label,
        instructions: InsnList,
    ) {
        visitor.instructions.insert(marker.info as LabelNode, instructions)
    }

    fun finishFrame(types: Array<Any>) {
        frameLocals = types
        firstFrame?.local = types.toMutableList()
    }

    fun fallsThrough(): Boolean {
        return when (visitor.instructions.last?.opcode) {
            Opcodes.GOTO, Opcodes.TABLESWITCH, Opcodes.LOOKUPSWITCH, Opcodes.ATHROW -> false
            in Opcodes.IRETURN..Opcodes.RETURN -> false
            else -> true
        }
    }

    fun insn(
        opcode: Int,
    ) = code { visitor.visitInsn(opcode) }

    fun load(
        opcode: Int,
        local: Int,
    ) = code { visitor.visitVarInsn(opcode, local) }

    fun store(
        opcode: Int,
        local: Int,
    ) = code { visitor.visitVarInsn(opcode, local) }

    fun int(
        value: Int,
    ) = code {
        when (value) {
            in -1..5 -> visitor.visitInsn(Opcodes.ICONST_0 + value)
            in Byte.MIN_VALUE..Byte.MAX_VALUE -> visitor.visitIntInsn(Opcodes.BIPUSH, value)
            in Short.MIN_VALUE..Short.MAX_VALUE -> visitor.visitIntInsn(Opcodes.SIPUSH, value)
            else -> visitor.visitLdcInsn(value)
        }
    }

    fun long(
        value: Long,
    ) = code {
        when (value) {
            0L -> visitor.visitInsn(Opcodes.LCONST_0)
            1L -> visitor.visitInsn(Opcodes.LCONST_1)
            else -> visitor.visitLdcInsn(value)
        }
    }

    fun float(
        bits: Int,
    ) = code {
        when {
            bits == 0 -> visitor.visitInsn(Opcodes.FCONST_0)
            bits == 1f.toRawBits() -> visitor.visitInsn(Opcodes.FCONST_1)
            bits == 2f.toRawBits() -> visitor.visitInsn(Opcodes.FCONST_2)
            Float.fromBits(bits).isNaN() -> {
                visitor.visitLdcInsn(bits)
                visitor.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "intBitsToFloat", "(I)F", false)
            }
            else -> visitor.visitLdcInsn(Float.fromBits(bits))
        }
    }

    fun double(
        bits: Long,
    ) = code {
        when {
            bits == 0L -> visitor.visitInsn(Opcodes.DCONST_0)
            bits == 1.0.toRawBits() -> visitor.visitInsn(Opcodes.DCONST_1)
            Double.fromBits(bits).isNaN() -> {
                visitor.visitLdcInsn(bits)
                visitor.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Double", "longBitsToDouble", "(J)D", false)
            }
            else -> visitor.visitLdcInsn(Double.fromBits(bits))
        }
    }

    fun string(
        value: String,
    ) = code { visitor.visitLdcInsn(value) }

    fun invokeStatic(
        method: MethodRef,
    ) = code {
        visitor.visitMethodInsn(Opcodes.INVOKESTATIC, internalName(method.owner), method.name, method.descriptor, false)
    }

    fun invokeVirtual(
        method: MethodRef,
    ) = code {
        visitor.visitMethodInsn(Opcodes.INVOKEVIRTUAL, internalName(method.owner), method.name, method.descriptor, false)
    }

    fun invokeInterface(
        method: MethodRef,
    ) = code {
        visitor.visitMethodInsn(Opcodes.INVOKEINTERFACE, internalName(method.owner), method.name, method.descriptor, true)
    }

    fun invokeSpecial(
        method: MethodRef,
    ) = code {
        visitor.visitMethodInsn(Opcodes.INVOKESPECIAL, internalName(method.owner), method.name, method.descriptor, false)
    }

    fun getField(
        field: RuntimeField,
    ) = getField(field.owner, field.name, field.descriptor)

    fun putField(
        field: RuntimeField,
    ) = putField(field.owner, field.name, field.descriptor)

    fun getField(
        owner: String,
        name: String,
        type: String,
    ) = code {
        visitor.visitFieldInsn(Opcodes.GETFIELD, internalName(owner), name, type)
    }

    fun putField(
        owner: String,
        name: String,
        type: String,
    ) = code {
        visitor.visitFieldInsn(Opcodes.PUTFIELD, internalName(owner), name, type)
    }

    fun getStatic(
        owner: String,
        name: String,
        type: String,
    ) = code {
        visitor.visitFieldInsn(Opcodes.GETSTATIC, internalName(owner), name, type)
    }

    fun putStatic(
        owner: String,
        name: String,
        type: String,
    ) = code {
        visitor.visitFieldInsn(Opcodes.PUTSTATIC, internalName(owner), name, type)
    }

    fun type(
        opcode: Int,
        type: String,
    ) = code { visitor.visitTypeInsn(opcode, internalName(type)) }

    fun newLongArray() {
        newArray(Opcodes.T_LONG)
    }

    fun newArray(elementType: Int) {
        code { visitor.visitIntInsn(Opcodes.NEWARRAY, elementType) }
    }

    fun newObjectArray() {
        type(Opcodes.ANEWARRAY, OBJECT_TYPE)
    }

    fun jump(
        opcode: Int,
        label: Label,
    ) = code { visitor.visitJumpInsn(opcode, label) }

    fun tableSwitch(
        minimum: Int,
        default: Label,
        targets: Array<Label>,
    ) = code {
        visitor.visitTableSwitchInsn(minimum, minimum + targets.size - 1, default, *targets)
    }

    fun lookupSwitch(
        default: Label,
        keys: IntArray,
        targets: Array<Label>,
    ) = code {
        visitor.visitLookupSwitchInsn(default, keys, targets)
    }

    fun tryCatch(
        start: Label,
        end: Label,
        handler: Label,
        type: String?,
    ) = visitor.visitTryCatchBlock(start, end, handler, type?.let(::internalName))

    /**
     * Marks the code that follows [start] with [line]. A later mark before any
     * code replaces it, so code is never marked twice at one offset, where the
     * JVM would report the first mark.
     */
    fun line(
        line: Int,
        start: Label,
    ) {
        pendingLine = line
        pendingLineStart = start
    }

    fun visit(instructions: MethodVisitor.() -> Unit) {
        code { visitor.instructions() }
    }

    fun removeDeadStores(firstLocalAfterParameters: Int) {
        removeDeadStores(visitor, frameLocals, firstLocalAfterParameters)
    }

    private var pendingLine = 0

    private var pendingLineStart: Label? = null

    private inline fun code(
        write: () -> Unit,
    ) {
        pendingLineStart?.let { start ->
            visitor.visitLineNumber(pendingLine, start)
            pendingLineStart = null
        }
        write()
        codeSinceFrame = true
    }
}
