package io.github.charlietap.chasm.compiler.backend.jvm.size

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import org.objectweb.asm.tree.VarInsnNode

internal fun maximumLength(instruction: AbstractInsnNode): Int {
    return when (instruction.type) {
        AbstractInsnNode.INSN -> OPERANDLESS_LENGTH
        AbstractInsnNode.VAR_INSN -> varLength(instruction.opcode, (instruction as VarInsnNode).`var`)
        AbstractInsnNode.IINC_INSN -> {
            val increment = instruction as IincInsnNode
            if (increment.`var` <= BYTE_MAX && increment.incr in Byte.MIN_VALUE..Byte.MAX_VALUE) 3 else WIDE_IINC_LENGTH
        }
        AbstractInsnNode.INT_INSN -> intOperandLength(instruction.opcode)
        AbstractInsnNode.METHOD_INSN -> invokeLength(instruction.opcode)
        AbstractInsnNode.INVOKE_DYNAMIC_INSN -> 5
        AbstractInsnNode.MULTIANEWARRAY_INSN -> 4
        AbstractInsnNode.FIELD_INSN,
        AbstractInsnNode.TYPE_INSN,
        AbstractInsnNode.JUMP_INSN,
        AbstractInsnNode.LDC_INSN,
        -> WIDE_OPERAND_LENGTH
        AbstractInsnNode.TABLESWITCH_INSN -> tableSwitchLength((instruction as TableSwitchInsnNode).labels.size)
        AbstractInsnNode.LOOKUPSWITCH_INSN -> lookupSwitchLength((instruction as LookupSwitchInsnNode).labels.size)
        else -> 0
    }
}

internal fun varLength(
    opcode: Int,
    local: Int,
): Int {
    return when {
        local <= SHORT_FORM_LOCALS && opcode != Opcodes.RET -> 1
        local <= BYTE_MAX -> 2
        else -> WIDE_LOCAL_LENGTH
    }
}

internal fun intOperandLength(opcode: Int): Int {
    return if (opcode == Opcodes.SIPUSH) 3 else 2
}

internal fun invokeLength(opcode: Int): Int {
    return if (opcode == Opcodes.INVOKEINTERFACE) 5 else 3
}

internal fun tableSwitchLength(targets: Int): Int {
    return SWITCH_HEADER + TABLE_HEADER + 4 * targets
}

internal fun lookupSwitchLength(targets: Int): Int {
    return SWITCH_HEADER + LOOKUP_HEADER + 8 * targets
}

internal const val OPERANDLESS_LENGTH = 1

internal const val WIDE_OPERAND_LENGTH = 3

private const val SHORT_FORM_LOCALS = 3

private const val BYTE_MAX = 255

private const val WIDE_LOCAL_LENGTH = 4

private const val WIDE_IINC_LENGTH = 6

private const val SWITCH_HEADER = 4

private const val TABLE_HEADER = 12

private const val LOOKUP_HEADER = 8
