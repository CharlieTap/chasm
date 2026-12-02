package io.github.charlietap.chasm.compiler.backend.jvm.size

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import org.objectweb.asm.tree.VarInsnNode

internal fun maximumLength(instruction: AbstractInsnNode): Int {
    val opcode = instruction.opcode
    return when {
        opcode < 0 -> 0
        instruction is VarInsnNode -> when {
            instruction.`var` <= SHORT_FORM_LOCALS && opcode != Opcodes.RET -> 1
            instruction.`var` <= BYTE_MAX -> 2
            else -> WIDE_LOCAL_LENGTH
        }
        instruction is IincInsnNode -> if (instruction.`var` <= BYTE_MAX && instruction.incr in Byte.MIN_VALUE..Byte.MAX_VALUE) 3 else WIDE_IINC_LENGTH
        instruction is IntInsnNode -> if (opcode == Opcodes.SIPUSH) 3 else 2
        instruction is LdcInsnNode -> 3
        instruction is TableSwitchInsnNode -> SWITCH_HEADER + TABLE_HEADER + 4 * instruction.labels.size
        instruction is LookupSwitchInsnNode -> SWITCH_HEADER + LOOKUP_HEADER + 8 * instruction.labels.size
        opcode == Opcodes.INVOKEINTERFACE || opcode == Opcodes.INVOKEDYNAMIC -> 5
        opcode == Opcodes.MULTIANEWARRAY -> 4
        opcode in Opcodes.GETSTATIC..Opcodes.INVOKESTATIC -> 3
        opcode == Opcodes.NEW || opcode == Opcodes.ANEWARRAY || opcode == Opcodes.CHECKCAST || opcode == Opcodes.INSTANCEOF -> 3
        opcode in Opcodes.IFEQ..Opcodes.JSR || opcode == Opcodes.IFNULL || opcode == Opcodes.IFNONNULL -> 3
        else -> 1
    }
}

private const val SHORT_FORM_LOCALS = 3

private const val BYTE_MAX = 255

private const val WIDE_LOCAL_LENGTH = 4

private const val WIDE_IINC_LENGTH = 6

private const val SWITCH_HEADER = 4

private const val TABLE_HEADER = 12

private const val LOOKUP_HEADER = 8
