package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.jvm.abi.ART_ESTIMATED_METHOD_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode

@InternalChasmApi
data class DexUnitSizeCounter(
    override val limit: Int = ART_ESTIMATED_METHOD_UNITS,
) : SizeCounter {

    override val dispatcherLimit: Int = limit

    override val chunkOverhead: Int = 220

    override fun total(method: MethodNode): Int {

        var units = 0
        var bytes = 0
        method.instructions.forEach { instruction ->
            units += dexUnitsOf(instruction)
            bytes += maximumLength(instruction)
        }

        return total(bytes, units)
    }

    override fun total(
        bytes: Int,
        dexUnits: Int,
    ): Int {
        return maxOf(dexUnits, scaled(bytes))
    }

    override fun exact(
        method: MethodNode,
        bytecodeLength: Int,
    ): Int {

        var units = 0
        method.instructions.forEach { instruction -> units += dexUnitsOf(instruction) }

        return maxOf(units, scaled(bytecodeLength))
    }

    override fun describe(size: Int): String {
        return "$size estimated DEX code units"
    }

    private fun scaled(bytes: Int): Int {
        return ((bytes.toLong() * limit + MAX_SHORT_BRANCH_METHOD_BYTES - 1) / MAX_SHORT_BRANCH_METHOD_BYTES).toInt()
    }
}

internal fun dexUnitsOf(instruction: AbstractInsnNode): Int {
    return when (instruction.type) {
        AbstractInsnNode.INSN -> operandlessUnits(instruction.opcode)
        AbstractInsnNode.VAR_INSN -> VAR_UNITS
        AbstractInsnNode.INT_INSN -> intOperandUnits(instruction.opcode, (instruction as IntInsnNode).operand)
        AbstractInsnNode.LDC_INSN -> constantUnits((instruction as LdcInsnNode).cst)
        AbstractInsnNode.METHOD_INSN -> invokeUnits((instruction as MethodInsnNode).desc)
        AbstractInsnNode.JUMP_INSN -> jumpUnits(instruction.opcode)
        AbstractInsnNode.FIELD_INSN -> FIELD_UNITS
        AbstractInsnNode.TYPE_INSN -> TYPE_UNITS
        AbstractInsnNode.IINC_INSN,
        AbstractInsnNode.MULTIANEWARRAY_INSN,
        -> 2
        AbstractInsnNode.TABLESWITCH_INSN -> tableSwitchUnits((instruction as TableSwitchInsnNode).labels.size)
        AbstractInsnNode.LOOKUPSWITCH_INSN -> lookupSwitchUnits((instruction as LookupSwitchInsnNode).labels.size)
        else -> 0
    }
}

internal fun operandlessUnits(opcode: Int): Int {
    return OPERANDLESS_INSTRUCTION_DEX_UNITS[opcode].toInt()
}

internal fun intOperandUnits(
    opcode: Int,
    operand: Int,
): Int {
    return if (opcode == Opcodes.NEWARRAY) 2 else intConstantUnits(operand.toLong())
}

internal fun constantUnits(constant: Any): Int {
    return when (constant) {
        is Int -> intConstantUnits(constant.toLong())
        is Long -> longConstantUnits(constant)
        is Float -> 3
        is Double -> 5
        else -> 2
    }
}

internal fun invokeUnits(descriptor: String): Int {
    return if (descriptor.endsWith(")V")) 3 else 4
}

internal fun jumpUnits(opcode: Int): Int {
    return if (opcode == Opcodes.GOTO) 1 else 2
}

internal fun tableSwitchUnits(targets: Int): Int {
    return 7 + 2 * targets
}

internal fun lookupSwitchUnits(targets: Int): Int {
    return 5 + 4 * targets
}

internal const val VAR_UNITS = 0

internal const val FIELD_UNITS = 2

internal const val TYPE_UNITS = 2

private fun intConstantUnits(value: Long): Int {
    return when (value) {
        in -8L..7L -> 1
        in Short.MIN_VALUE..Short.MAX_VALUE -> 2
        else -> 3
    }
}

private fun longConstantUnits(value: Long): Int {
    return when (value) {
        in Short.MIN_VALUE..Short.MAX_VALUE -> 2
        in Int.MIN_VALUE..Int.MAX_VALUE -> 3
        else -> 5
    }
}

private val OPERANDLESS_INSTRUCTION_DEX_UNITS = ByteArray(Opcodes.MONITOREXIT + 1).apply {
    fill(1, Opcodes.ACONST_NULL, Opcodes.ICONST_5 + 1)
    fill(2, Opcodes.LCONST_0, Opcodes.LCONST_1 + 1)
    fill(3, Opcodes.FCONST_0, Opcodes.FCONST_2 + 1)
    fill(5, Opcodes.DCONST_0, Opcodes.DCONST_1 + 1)
    fill(2, Opcodes.IALOAD, Opcodes.SALOAD + 1)
    fill(2, Opcodes.IASTORE, Opcodes.SASTORE + 1)
    fill(2, Opcodes.IADD, Opcodes.LXOR + 1)
    fill(1, Opcodes.INEG, Opcodes.DNEG + 1)
    fill(1, Opcodes.I2L, Opcodes.I2S + 1)
    fill(2, Opcodes.LCMP, Opcodes.DCMPG + 1)
    fill(1, Opcodes.IRETURN, Opcodes.RETURN + 1)
    fill(1, Opcodes.ARRAYLENGTH, Opcodes.ATHROW + 1)
}
