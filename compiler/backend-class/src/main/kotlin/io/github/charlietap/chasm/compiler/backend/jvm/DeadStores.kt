package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.setBit
import io.github.charlietap.chasm.compiler.backend.jvm.size.EstimatedSize
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

internal class LocalSet {

    private var words = LongArray(1)

    fun add(local: Int) {

        val word = local ushr 6
        if (word >= words.size) {
            words = words.copyOf(maxOf(word + 1, words.size * 2))
        }

        words.setBit(local)
    }

    operator fun contains(local: Int): Boolean {
        return local ushr 6 < words.size && words.hasBit(local)
    }
}

internal fun removeDeadStores(
    node: MethodNode,
    stores: List<VarInsnNode>,
    readLocals: LocalSet,
    firstLocalAfterParameters: Int,
    frameLocals: Array<Any>,
    firstFrame: FrameNode?,
    size: EstimatedSize,
) {

    val deadLocals = BooleanArray(frameLocals.sumOf { type -> localSlotCount(type) })
    var removedAny = false
    for (store in stores) {

        val local = store.`var`
        if (local < firstLocalAfterParameters || local in readLocals) {
            continue
        }

        val valueStart = storedValueStart(store) ?: continue
        deadLocals[local] = true
        removedAny = true

        var current: AbstractInsnNode = valueStart
        while (current !== store) {
            val following = current.next
            size.remove(current)
            node.instructions.remove(current)
            current = following
        }
        size.remove(store)
        node.instructions.remove(store)
    }

    if (removedAny && firstFrame != null) {
        firstFrame.local = frameLocalsWithDeadAsTop(frameLocals, deadLocals)
    }
}

private fun storedValueStart(store: VarInsnNode): AbstractInsnNode? {

    val producer = store.previous ?: return null

    return when {
        producer.opcode in Opcodes.ACONST_NULL..Opcodes.LDC -> producer
        producer.opcode in Opcodes.ILOAD..Opcodes.ALOAD -> producer
        producer.opcode == Opcodes.DUP || producer.opcode == Opcodes.DUP2 -> producer
        producer is MethodInsnNode && producer.isBitCast() -> {

            val operand = producer.previous ?: return null

            when {
                operand.opcode in Opcodes.ILOAD..Opcodes.DLOAD -> operand
                operand.opcode == Opcodes.L2I || operand.opcode == Opcodes.I2L ->
                    operand.previous?.takeIf { load -> load.opcode in Opcodes.ILOAD..Opcodes.DLOAD }
                else -> null
            }
        }
        else -> null
    }
}

private fun MethodInsnNode.isBitCast(): Boolean {
    return opcode == Opcodes.INVOKESTATIC && when (owner) {
        "java/lang/Float" -> name == "intBitsToFloat" || name == "floatToRawIntBits"
        "java/lang/Double" -> name == "longBitsToDouble" || name == "doubleToRawLongBits"
        else -> false
    }
}

private fun frameLocalsWithDeadAsTop(
    frameLocals: Array<Any>,
    deadLocals: BooleanArray,
): List<Any> {

    val types = ArrayList<Any>(frameLocals.size + deadLocals.count { dead -> dead })
    var local = 0
    for (type in frameLocals) {
        if (deadLocals[local]) {
            repeat(localSlotCount(type)) { _ -> types += Opcodes.TOP }
        } else {
            types += type
        }
        local += localSlotCount(type)
    }

    while (types.lastOrNull() == Opcodes.TOP) types.removeAt(types.lastIndex)

    return types
}

private fun localSlotCount(type: Any): Int {
    return if (type == Opcodes.LONG || type == Opcodes.DOUBLE) 2 else 1
}
