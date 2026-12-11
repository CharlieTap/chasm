package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.CALL_STACK_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_STACK_LIMIT
import io.github.charlietap.chasm.compiler.backend.abi.MAX_UNCHARGED_LEAF_FRAME_COST
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.SAVE_STACK
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.klaas.CodeMark
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.IntPatch
import io.github.charlietap.klaas.LocalKind

internal fun LowerContext.lowerPrologue(
    frameCost: Int,
): CodeMark {
    enterPrologue()
    val scratchMark = initializeScratch()
    emit.long(0L)
    emit.store(LocalKind.Long, locals.frameSaved)
    emit.int(0)
    emit.store(LocalKind.Int, locals.frameBase)
    emit.insn(Instruction.PushNull)
    emit.store(LocalKind.Reference, locals.frameArray)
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
                emit.load(LocalKind.Int, local)
                storeInt(index)
            }
            "F" -> {
                emit.load(LocalKind.Float, local)
                storeFloat(index)
            }
            "D" -> {
                emit.load(LocalKind.Double, local)
                storeDouble(index)
            }
            OBJECT_TYPE -> {
                emit.load(LocalKind.Reference, local)
                storeObject(index)
            }
            else -> {
                emit.load(LocalKind.Long, local)
                storeLong(index)
            }
        }
    }
    for (slot in parameterCount until frame.frameSlots) initialize(slot, frame.initialValues[slot])
    if (function.exceptions != null) {
        pushContext()
        emit.invokeStatic(SAVE_STACK)
        emit.store(LocalKind.Long, locals.stackSaved)
    }
    if (!facts.plan.isLeaf || frameCost > MAX_UNCHARGED_LEAF_FRAME_COST) {
        chargeStackBudget(frameCost)
    }
    return scratchMark
}

private fun LowerContext.storeArgument(
    index: Int,
    descriptor: String,
) {
    if (descriptor == OBJECT_TYPE) {
        emit.load(LocalKind.Reference, locals.parameterLocals[1])
        emit.int(index)
        emit.insn(Instruction.ArrayLoadReference)
        storeObject(index)
        return
    }
    emit.load(LocalKind.Reference, locals.parameterLocals[0])
    emit.int(index)
    emit.insn(Instruction.ArrayLoadLong)
    storeLong(index)
}

internal fun LowerContext.chargeStackBudget(frameCost: Int) {

    emit.load(LocalKind.Int, Locals.DEPTH)
    addStackCharge(emit.patchableInt(frameCost), frameCost)
    emit.insn(Instruction.AddInt)
    emit.insn(Instruction.Dup)
    emit.store(LocalKind.Int, Locals.DEPTH)

    emit.load(LocalKind.Reference, Locals.CONTEXT)
    emit.getField(CONTEXT_STACK_LIMIT)
    val fits = emit.label()
    emit.branch(Condition.IntNotGreater, fits)
    trap(CALL_STACK_EXHAUSTED)
    emit.place(fits)
}

internal fun LowerContext.initializeScratch(): CodeMark {

    val scratchMark = emit.mark()
    if (locals.callLane >= 0) {
        emit.insn(Instruction.PushNull)
        emit.store(LocalKind.Reference, locals.callLane)
    }
    initializeMemory()

    return scratchMark
}

internal fun LowerContext.finishLocals(scratchMark: CodeMark) {

    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    val initialisers = emit.mark()
    var initialised = false
    for (index in 0 until locals.scratchCount) {
        val local = locals.scratchLocalAt(index)
        if (!emit.reads(local)) {
            emit.dead(local)
            continue
        }
        initialised = true
        when (locals.scratchKindAt(index)) {
            LocalKind.Long -> {
                emit.long(0L)
                emit.store(LocalKind.Long, local)
            }
            LocalKind.Int -> {
                emit.int(0)
                emit.store(LocalKind.Int, local)
            }
            else -> {
                emit.insn(Instruction.PushNull)
                emit.store(LocalKind.Reference, local)
            }
        }
    }
    if (initialised) {
        emit.moveBefore(initialisers, scratchMark)
    }

    val unclaimed = frameCost(locals.upperBound) - frameCost(locals.size)
    for (charge in 0 until stackChargeCount) {
        emit.patchInt(IntPatch(stackCharges[charge]), stackChargeCosts[charge], stackChargeCosts[charge] - unclaimed)
    }
    emit.removeDeadStores(locals.firstLocalAfterParameters)
    emit.finishFrame(locals.frameTypes(emit))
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
        emit.insn(Instruction.PushNull)
        emit.store(LocalKind.Reference, locals.objectSlot(slot))
    }
    if (!locals.holdsNumber(slot)) {
        return
    }
    val local = locals.slot(slot)
    when (locals.kind(slot)) {
        SlotKindFlow.INT -> {
            emit.int(bits.toInt())
            emit.store(LocalKind.Int, local)
        }
        SlotKindFlow.FLOAT -> {
            emit.float(bits.toInt())
            emit.store(LocalKind.Float, local)
        }
        SlotKindFlow.DOUBLE -> {
            emit.double(bits)
            emit.store(LocalKind.Double, local)
        }
        else -> {
            pushLong(Operand.Immediate(bits))
            emit.store(LocalKind.Long, local)
        }
    }
    initializeShadows(slot, bits)
}
