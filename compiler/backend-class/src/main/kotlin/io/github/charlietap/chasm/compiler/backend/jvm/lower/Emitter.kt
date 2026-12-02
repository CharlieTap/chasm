package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.LocalSet
import io.github.charlietap.chasm.compiler.backend.jvm.removeDeadStores
import io.github.charlietap.chasm.compiler.backend.jvm.size.EstimatedSize
import io.github.charlietap.chasm.compiler.backend.jvm.size.FIELD_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.OPERANDLESS_LENGTH
import io.github.charlietap.chasm.compiler.backend.jvm.size.TYPE_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.VAR_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.WIDE_OPERAND_LENGTH
import io.github.charlietap.chasm.compiler.backend.jvm.size.constantUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.intOperandLength
import io.github.charlietap.chasm.compiler.backend.jvm.size.intOperandUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.invokeLength
import io.github.charlietap.chasm.compiler.backend.jvm.size.invokeUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.jumpUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.lookupSwitchLength
import io.github.charlietap.chasm.compiler.backend.jvm.size.lookupSwitchUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.operandlessUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.tableSwitchLength
import io.github.charlietap.chasm.compiler.backend.jvm.size.tableSwitchUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.varLength
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

internal class Emitter(
    private val visitor: MethodNode,
) {

    val size = EstimatedSize()

    private var framed = false

    private var firstFrame: FrameNode? = null

    private var frameLocals: Array<Any> = emptyArray()

    private var codeSinceFrame = true

    private val readLocals = LocalSet()

    private val stores = ArrayList<VarInsnNode>()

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
        count(WIDE_OPERAND_LENGTH, constantUnits(value))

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

        size.remove(node)
        size.add(replacement)
        visitor.instructions.set(node, replacement)
    }

    fun spliceAfter(
        marker: Label,
        instructions: InsnList,
    ) {

        recordFrom(instructions.first)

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
    ) = code(OPERANDLESS_LENGTH, operandlessUnits(opcode)) { visitor.visitInsn(opcode) }

    fun load(
        opcode: Int,
        local: Int,
    ) {
        code(varLength(opcode, local), VAR_UNITS) { visitor.visitVarInsn(opcode, local) }
        if (nesting == 0) {
            readLocals.add(local)
        }
    }

    fun store(
        opcode: Int,
        local: Int,
    ) {
        code(varLength(opcode, local), VAR_UNITS) { visitor.visitVarInsn(opcode, local) }
        if (nesting == 0) {
            stores += visitor.instructions.last as VarInsnNode
        }
    }

    fun int(
        value: Int,
    ) {
        when (value) {
            in -1..5 -> insn(Opcodes.ICONST_0 + value)
            in Byte.MIN_VALUE..Byte.MAX_VALUE -> intOperand(Opcodes.BIPUSH, value)
            in Short.MIN_VALUE..Short.MAX_VALUE -> intOperand(Opcodes.SIPUSH, value)
            else -> constant(value)
        }
    }

    fun long(
        value: Long,
    ) {
        when (value) {
            0L -> insn(Opcodes.LCONST_0)
            1L -> insn(Opcodes.LCONST_1)
            else -> constant(value)
        }
    }

    fun float(
        bits: Int,
    ) {
        when {
            bits == 0 -> insn(Opcodes.FCONST_0)
            bits == 1f.toRawBits() -> insn(Opcodes.FCONST_1)
            bits == 2f.toRawBits() -> insn(Opcodes.FCONST_2)
            Float.fromBits(bits).isNaN() -> {
                constant(bits)
                invoke(Opcodes.INVOKESTATIC, "java/lang/Float", "intBitsToFloat", "(I)F", false)
            }
            else -> constant(Float.fromBits(bits))
        }
    }

    fun double(
        bits: Long,
    ) {
        when {
            bits == 0L -> insn(Opcodes.DCONST_0)
            bits == 1.0.toRawBits() -> insn(Opcodes.DCONST_1)
            Double.fromBits(bits).isNaN() -> {
                constant(bits)
                invoke(Opcodes.INVOKESTATIC, "java/lang/Double", "longBitsToDouble", "(J)D", false)
            }
            else -> constant(Double.fromBits(bits))
        }
    }

    fun string(
        value: String,
    ) = constant(value)

    fun invokeStatic(
        method: MethodRef,
    ) = invoke(Opcodes.INVOKESTATIC, method.ownerInternalName, method.name, method.descriptor, false)

    fun invokeVirtual(
        method: MethodRef,
    ) = invoke(Opcodes.INVOKEVIRTUAL, method.ownerInternalName, method.name, method.descriptor, false)

    fun invokeInterface(
        method: MethodRef,
    ) = invoke(Opcodes.INVOKEINTERFACE, method.ownerInternalName, method.name, method.descriptor, true)

    fun invokeSpecial(
        method: MethodRef,
    ) = invoke(Opcodes.INVOKESPECIAL, method.ownerInternalName, method.name, method.descriptor, false)

    fun getField(
        field: RuntimeField,
    ) = field(Opcodes.GETFIELD, field.ownerInternalName, field.name, field.descriptor)

    fun putField(
        field: RuntimeField,
    ) = field(Opcodes.PUTFIELD, field.ownerInternalName, field.name, field.descriptor)

    fun getField(
        owner: String,
        name: String,
        type: String,
    ) = field(Opcodes.GETFIELD, internalName(owner), name, type)

    fun putField(
        owner: String,
        name: String,
        type: String,
    ) = field(Opcodes.PUTFIELD, internalName(owner), name, type)

    fun getStatic(
        owner: String,
        name: String,
        type: String,
    ) = field(Opcodes.GETSTATIC, internalName(owner), name, type)

    fun putStatic(
        owner: String,
        name: String,
        type: String,
    ) = field(Opcodes.PUTSTATIC, internalName(owner), name, type)

    fun type(
        opcode: Int,
        type: String,
    ) = code(WIDE_OPERAND_LENGTH, TYPE_UNITS) { visitor.visitTypeInsn(opcode, internalName(type)) }

    fun newLongArray() {
        newArray(Opcodes.T_LONG)
    }

    fun newArray(elementType: Int) {
        intOperand(Opcodes.NEWARRAY, elementType)
    }

    fun newObjectArray() {
        type(Opcodes.ANEWARRAY, OBJECT_TYPE)
    }

    fun jump(
        opcode: Int,
        label: Label,
    ) = code(WIDE_OPERAND_LENGTH, jumpUnits(opcode)) { visitor.visitJumpInsn(opcode, label) }

    fun tableSwitch(
        minimum: Int,
        default: Label,
        targets: Array<Label>,
    ) = code(tableSwitchLength(targets.size), tableSwitchUnits(targets.size)) {
        visitor.visitTableSwitchInsn(minimum, minimum + targets.size - 1, default, *targets)
    }

    fun lookupSwitch(
        default: Label,
        keys: IntArray,
        targets: Array<Label>,
    ) = code(lookupSwitchLength(targets.size), lookupSwitchUnits(targets.size)) {
        visitor.visitLookupSwitchInsn(default, keys, targets)
    }

    private fun intOperand(
        opcode: Int,
        operand: Int,
    ) = code(intOperandLength(opcode), intOperandUnits(opcode, operand)) { visitor.visitIntInsn(opcode, operand) }

    private fun constant(
        value: Any,
    ) = code(WIDE_OPERAND_LENGTH, constantUnits(value)) { visitor.visitLdcInsn(value) }

    private fun invoke(
        opcode: Int,
        owner: String,
        name: String,
        descriptor: String,
        isInterface: Boolean,
    ) = code(invokeLength(opcode), invokeUnits(descriptor)) {
        visitor.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
    }

    private fun field(
        opcode: Int,
        owner: String,
        name: String,
        descriptor: String,
    ) = code(WIDE_OPERAND_LENGTH, FIELD_UNITS) { visitor.visitFieldInsn(opcode, owner, name, descriptor) }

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

        markLine()

        val last = visitor.instructions.last
        nesting++
        visitor.instructions()
        nesting--
        if (nesting == 0) {
            recordFrom(if (last == null) visitor.instructions.first else last.next)
        }
        codeSinceFrame = true
    }

    fun removeDeadStores(firstLocalAfterParameters: Int) {

        removeDeadStores(visitor, stores, readLocals, firstLocalAfterParameters, frameLocals, firstFrame, size)
    }

    private var pendingLine = 0

    private var pendingLineStart: Label? = null

    private var nesting = 0

    private inline fun code(
        bytes: Int,
        dexUnits: Int,
        write: () -> Unit,
    ) {

        markLine()
        write()
        count(bytes, dexUnits)
        codeSinceFrame = true
    }

    private fun markLine() {

        val start = pendingLineStart ?: return
        visitor.visitLineNumber(pendingLine, start)
        pendingLineStart = null
    }

    private fun count(
        bytes: Int,
        dexUnits: Int,
    ) {

        if (nesting == 0) {
            size.add(bytes, dexUnits)
        }
    }

    private fun recordFrom(first: AbstractInsnNode?) {
        var node = first
        while (node != null) {
            record(node)
            node = node.next
        }
    }

    private fun record(node: AbstractInsnNode) {

        size.add(node)

        when {
            node is IincInsnNode -> readLocals.add(node.`var`)
            node is VarInsnNode && node.opcode in Opcodes.ILOAD..Opcodes.ALOAD -> readLocals.add(node.`var`)
            node is VarInsnNode && node.opcode in Opcodes.ISTORE..Opcodes.ASTORE -> stores += node
        }
    }
}
