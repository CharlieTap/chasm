package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FRAME
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.klaas.CodeMark
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind

internal val CHUNK_ARGUMENTS = listOf("I", "I", "[Ljava/lang/Object;")

internal fun LowerContext.lowerChunkBody(): CodeMark {
    val chunk = checkNotNull(chunk)
    enterPrologue()
    val scratchMark = initializeScratch()
    emit.long(0L)
    emit.store(LocalKind.Long, locals.frameSaved)
    emit.load(LocalKind.Int, locals.argumentLocals[0])
    emit.store(LocalKind.Int, locals.frameBase)
    emit.load(LocalKind.Reference, locals.argumentLocals[2])
    emit.store(LocalKind.Reference, locals.objectFrame)
    val reloaded = reloadedSlots(chunk)
    if (reloaded.any { slot -> locals.holdsNumber(slot) }) {
        pushContext()
        emit.invokeStatic(FRAME)
    } else {
        emit.insn(Instruction.PushNull)
    }
    emit.store(LocalKind.Reference, locals.frameArray)
    if (chunk.protects) {
        emit.load(LocalKind.Int, locals.frameBase)
        emit.insn(Instruction.IntToLong)
        emit.int(32)
        emit.insn(Instruction.ShlLong)
        emit.load(LocalKind.Int, locals.frameBase)
        emit.int(frame.frameSlots)
        emit.insn(Instruction.AddInt)
        emit.insn(Instruction.IntToLong)
        emit.insn(Instruction.OrLong)
        emit.store(LocalKind.Long, locals.stackSaved)
    }
    loadSlots(chunk, reloaded)
    val entries = chunk.entries
    val unknown = emit.label()
    emit.load(LocalKind.Int, locals.argumentLocals[1])
    emit.tableSwitch(0, unknown, labelTable(entries.size) { index -> placement(entries[index]) })
    emit.place(unknown)
    trap(UNREACHABLE)

    lowerPositions(chunk.start until chunk.end)
    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    emit.place(chunk.endMarker)
    if (chunk.end < function.instructions.size) {
        emit.goto(label(chunk.end))
    } else {
        emit.place(bodyEnd)
        trap(UNREACHABLE)
    }
    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    lowerExceptionHandling()
    lowerOutOfLine()
    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    lowerExits()

    return scratchMark
}

private fun LowerContext.reloadedSlots(chunk: Chunk): List<Int> {

    val reloads = chunk.reloads
    return locals.heldSlots.filter { slot -> reloads == null || reloads[slot] }
}

private fun LowerContext.loadSlots(
    chunk: Chunk,
    reloaded: List<Int>,
) {

    val reloads = chunk.reloads
    locals.heldSlots.forEach { slot -> if (reloads != null && !reloads[slot]) initialize(slot, frame.initialValues[slot]) }

    for (slot in reloaded) {
        if (locals.holdsObject(slot)) {
            emit.load(LocalKind.Reference, locals.objectFrame)
            emit.int(slot)
            emit.insn(Instruction.ArrayLoadReference)
            emit.store(LocalKind.Reference, locals.objectSlot(slot))
        }
        if (!locals.holdsNumber(slot)) {
            continue
        }
        emit.load(LocalKind.Reference, locals.frameArray)
        frameIndex(slot)
        emit.insn(Instruction.ArrayLoadLong)
        val local = locals.slot(slot)
        when (locals.kind(slot)) {
            SlotKindFlow.INT -> {
                emit.insn(Instruction.LongToInt)
                emit.store(LocalKind.Int, local)
            }
            SlotKindFlow.FLOAT -> {
                emit.insn(Instruction.LongToInt)
                emit.invokeStatic(INT_BITS_TO_FLOAT)
                emit.store(LocalKind.Float, local)
            }
            SlotKindFlow.DOUBLE -> {
                emit.invokeStatic(LONG_BITS_TO_DOUBLE)
                emit.store(LocalKind.Double, local)
            }
            else -> emit.store(LocalKind.Long, local)
        }
        refreshShadows(slot)
    }
}

private fun LowerContext.lowerExits() {
    val chunk = checkNotNull(chunk)
    chunk.exits.forEach { (target, label) ->
        emit.place(label)
        emit.int(chunk.continuation(target))
        emit.store(LocalKind.Int, locals.exitPosition)
        emit.goto(chunk.spill)
    }
    if (chunk.exits.isEmpty() && !chunk.leavesAnywhere) return
    emit.place(chunk.spill)
    val spills = chunk.spills
    val spilled = locals.heldSlots.filter { slot -> spills == null || spills[slot] }
    if (spilled.any { slot -> locals.holdsNumber(slot) }) {
        pushContext()
        emit.invokeStatic(FRAME)
        emit.store(LocalKind.Reference, locals.scratchValues)
    }
    for (slot in spilled) {
        if (locals.holdsObject(slot)) {
            emit.load(LocalKind.Reference, locals.objectFrame)
            emit.int(slot)
            emit.load(LocalKind.Reference, locals.objectSlot(slot))
            emit.insn(Instruction.ArrayStoreReference)
        }
        if (!locals.holdsNumber(slot)) {
            continue
        }
        emit.load(LocalKind.Reference, locals.scratchValues)
        frameIndex(slot)
        val local = locals.slot(slot)
        when (locals.kind(slot)) {
            SlotKindFlow.INT -> {
                emit.load(LocalKind.Int, local)
                emit.insn(Instruction.IntToLong)
            }
            SlotKindFlow.FLOAT -> {
                emit.load(LocalKind.Float, local)
                emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
                emit.insn(Instruction.IntToLong)
            }
            SlotKindFlow.DOUBLE -> {
                emit.load(LocalKind.Double, local)
                emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
            }
            else -> emit.load(LocalKind.Long, local)
        }
        emit.insn(Instruction.ArrayStoreLong)
    }
    emit.load(LocalKind.Int, locals.exitPosition)
    emit.returnValue(LocalKind.Int)
}

private fun LowerContext.frameIndex(
    slot: Int,
) {
    emit.load(LocalKind.Int, locals.frameBase)
    emit.int(slot)
    emit.insn(Instruction.AddInt)
}
