package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.CALL_STACK_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.MAX_UNCHARGED_LEAF_FRAME_COST
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.SAVE_STACK
import io.github.charlietap.chasm.compiler.backend.abi.STACK_LIMIT_FIELD
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.VarInsnNode

internal fun LowerContext.lowerPrologue(
    frameCost: Int,
) {
    enterPrologue()
    initializeScratch()
    emit.long(0L)
    emit.store(Opcodes.LSTORE, locals.frameSaved)
    emit.int(0)
    emit.store(Opcodes.ISTORE, locals.frameBase)
    emit.insn(Opcodes.ACONST_NULL)
    emit.store(Opcodes.ASTORE, locals.frameArray)
    for (slot in 0 until parameterCount) {
        initialize(slot, 0L)
    }
    parameterDescriptors.forEachIndexed { index, descriptor ->
        if (argumentArray) {
            return@forEachIndexed storeArgument(index, descriptor)
        }
        val local = locals.parameterLocals[index]
        when (descriptor) {
            "I" -> {
                emit.load(Opcodes.ILOAD, local)
                storeInt(index)
            }
            "F" -> {
                emit.load(Opcodes.FLOAD, local)
                storeFloat(index)
            }
            "D" -> {
                emit.load(Opcodes.DLOAD, local)
                storeDouble(index)
            }
            OBJECT_TYPE -> {
                emit.load(Opcodes.ALOAD, local)
                storeObject(index)
            }
            else -> {
                emit.load(Opcodes.LLOAD, local)
                storeLong(index)
            }
        }
    }
    for (slot in parameterCount until frame.frameSlots) initialize(slot, frame.initialValues[slot])
    if (function.exceptions != null) {
        pushContext()
        emit.invokeStatic(SAVE_STACK)
        emit.store(Opcodes.LSTORE, locals.stackSaved)
    }
    if (!facts.plan.isLeaf || frameCost > MAX_UNCHARGED_LEAF_FRAME_COST) {
        chargeStackBudget(frameCost)
    }
}

private fun LowerContext.storeArgument(
    index: Int,
    descriptor: String,
) {
    if (descriptor == OBJECT_TYPE) {
        emit.load(Opcodes.ALOAD, locals.parameterLocals[1])
        emit.int(index)
        emit.insn(Opcodes.AALOAD)
        storeObject(index)
        return
    }
    emit.load(Opcodes.ALOAD, locals.parameterLocals[0])
    emit.int(index)
    emit.insn(Opcodes.LALOAD)
    storeLong(index)
}

internal fun LowerContext.chargeStackBudget(frameCost: Int) {

    emit.load(Opcodes.ILOAD, Locals.DEPTH)
    stackCharges += emit.patchableInt(frameCost) to frameCost
    emit.insn(Opcodes.IADD)
    emit.insn(Opcodes.DUP)
    emit.store(Opcodes.ISTORE, Locals.DEPTH)

    emit.load(Opcodes.ALOAD, Locals.CONTEXT)
    emit.getField(CONTEXT_TYPE, STACK_LIMIT_FIELD, "I")
    val fits = emit.label()
    emit.jump(Opcodes.IF_ICMPLE, fits)
    trap(CALL_STACK_EXHAUSTED)
    emit.place(fits)
}

internal fun LowerContext.initializeScratch() {
    emit.placeWithoutFrame(scratchMarker)
    if (locals.callLane >= 0) {
        emit.insn(Opcodes.ACONST_NULL)
        emit.store(Opcodes.ASTORE, locals.callLane)
    }
    initializeMemory()
}

internal fun LowerContext.finishLocals() {

    val initialisers = InsnList()
    for (local in locals.scratchLocals) {
        when (locals.scratchType(local)) {
            Opcodes.LONG -> {
                initialisers.add(InsnNode(Opcodes.LCONST_0))
                initialisers.add(VarInsnNode(Opcodes.LSTORE, local))
            }
            Opcodes.INTEGER -> {
                initialisers.add(InsnNode(Opcodes.ICONST_0))
                initialisers.add(VarInsnNode(Opcodes.ISTORE, local))
            }
            else -> {
                initialisers.add(InsnNode(Opcodes.ACONST_NULL))
                initialisers.add(VarInsnNode(Opcodes.ASTORE, local))
            }
        }
    }
    emit.spliceAfter(scratchMarker, initialisers)

    val unclaimed = frameCost(locals.upperBound) - frameCost(locals.size)
    stackCharges.forEach { (node, charged) -> emit.patchInt(node, charged - unclaimed) }
    emit.finishFrame(locals.frameTypes)
}

internal fun frameCost(words: Int): Int {
    return (words * LOCAL_BYTES + FRAME_OVERHEAD_BYTES + UNIT_BYTES - 1) / UNIT_BYTES
}

private const val LOCAL_BYTES = 8

private const val FRAME_OVERHEAD_BYTES = 256

private const val UNIT_BYTES = 32

internal fun LowerContext.initialize(
    slot: Int,
    bits: Long,
) {
    if (locals.holdsObject(slot)) {
        emit.insn(Opcodes.ACONST_NULL)
        emit.store(Opcodes.ASTORE, locals.objectSlot(slot))
    }
    if (!locals.holdsNumber(slot)) {
        return
    }
    val local = locals.slot(slot)
    when (locals.kind(slot)) {
        SlotKindFlow.INT -> {
            emit.int(bits.toInt())
            emit.store(Opcodes.ISTORE, local)
        }
        SlotKindFlow.FLOAT -> {
            emit.float(bits.toInt())
            emit.store(Opcodes.FSTORE, local)
        }
        SlotKindFlow.DOUBLE -> {
            emit.double(bits)
            emit.store(Opcodes.DSTORE, local)
        }
        else -> {
            pushLong(Operand.Immediate(bits))
            emit.store(Opcodes.LSTORE, local)
        }
    }
    initializeShadows(slot, bits)
}
