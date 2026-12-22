package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.abi.FRAME
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.shape.EntryStubSizes
import io.github.charlietap.chasm.compiler.backend.shape.SlotSet
import io.github.charlietap.dexter.ArrayKind

internal fun LowerContext.lowerChunkBody() {

    val chunk = checkNotNull(chunk)
    enterPrologue()
    lowerChunkPrologue(chunk)

    lowerPositions(chunk.start, chunk.end)
    if (chunk.end == function.instructions.size) {
        emit.place(bodyEnd)
        returnUnreachable()
    } else if (facts.plan.table.jumps.fallsThrough[chunk.end - 1]) {
        emit.gotoLabel(label(chunk.end))
    }

    lowerOutOfLine()
    lowerExits(chunk)
}

private fun LowerContext.lowerChunkPrologue(
    chunk: Chunk,
) {
    emit.moveObject(Registers.CONTEXT, registers.contextParameter)
    emit.move(Registers.DEPTH, registers.depthParameter)
    emit.moveObject(registers.binding, registers.bindingParameter)
    emit.move(registers.frameBase, registers.parameter(0))
    emit.moveObject(registers.objectFrame, registers.parameter(2))
    if (chunk.usesMemory) refreshMemory()
    if (chunk.usesMemory && analysis.unsafeMemory) {
        loadObject(Registers.OBJECT, Resource.Unsafe)
        emit.moveObject(registers.unsafe, Registers.OBJECT)
        emit.constWide(registers.byteArrayBase, checkNotNull(worker.options.byteArrayBaseOffset))
        worker.emissionFacts.embedByteArrayBase()
    }
    analysis.cachedConstants.forEachIndexed { index, constant ->
        if (!chunk.constants[index]) {
            return@forEachIndexed
        }
        loadObject(Registers.OBJECT, constant)
        emit.moveObject(registers.cachedConstant(index), Registers.OBJECT)
    }
    cachesLoaded = true
    openWindow()
    if (facts.lanes.valueWords > 0) {
        emit.const(Registers.I0, 0)
        emit.moveObject(registers.callBuffer, Registers.I0)
    }
    lowerEntries(chunk)
}

private fun LowerContext.lowerEntries(chunk: Chunk) {

    val entries = chunk.entries
    val frameLoaded = loadSlots(chunk.paths.sharedLoads, frameLoaded = false)

    val labels = entries.mapTo(ArrayList(entries.size)) { entry -> label(entry) }
    val stubs = chunk.paths.entryStubs(ENTRY_STUB_SIZES).map { stub -> stub to emit.freshLabel() }
    stubs.forEach { (stub, stubLabel) -> stub.entries.forEach { entry -> labels[entry] = stubLabel } }

    emit.move(Registers.I0, registers.parameter(1))
    emit.packedSwitch(Registers.I0, 0, labels)
    trap(UNREACHABLE)

    for ((stub, stubLabel) in stubs) {

        emit.place(stubLabel)
        loadSlots(stub.slots, frameLoaded)

        if (stub.entries.size > 1) {
            emit.move(Registers.I0, registers.parameter(1))
            emit.packedSwitch(Registers.I0, stub.span.first, stub.span.map { entry -> label(entries[stub.entryAt(entry)]) })
        }
        emit.gotoLabel(label(entries[stub.span.last]))
    }
}

private val ENTRY_STUB_SIZES = EntryStubSizes(load = 8, switchCase = 2, switch = 8)

private fun LowerContext.loadSlots(
    slots: SlotSet,
    frameLoaded: Boolean,
): Boolean {

    var loaded = frameLoaded
    for (slot in slots.toList()) {

        if (registers.holds(slot, SlotKindFlow.OBJECT)) {
            loadFrameReference(slot)
        }
        if (registers.heldMask(slot) and SlotKindFlow.homeBit(SlotKindFlow.OBJECT).inv() == 0) {
            continue
        }
        if (!loaded) {
            loadFrameArray()
            loaded = true
        }

        frameIndex(Registers.I2, slot)
        emit.arrayGet(ArrayKind.Wide, Registers.W0, Registers.OBJECT, Registers.I2)
        forEachKind(registers.heldMask(slot)) { kind -> if (kind != SlotKindFlow.OBJECT) decodeInto(slot, kind, Registers.W0) }
    }

    return loaded
}

private fun LowerContext.loadFrameReference(slot: Int) {
    emit.moveObject(Registers.SECOND_OBJECT, registers.objectFrame)
    emit.const(Registers.I1, slot)
    emit.arrayGet(ArrayKind.Object, Registers.THIRD_OBJECT, Registers.SECOND_OBJECT, Registers.I1)
    emit.moveObject(registers.home(slot, SlotKindFlow.OBJECT, position), Registers.THIRD_OBJECT)
}

internal fun LowerContext.spillReference(
    slot: Int,
    register: Int,
) {
    emit.moveObject(Registers.SECOND_OBJECT, registers.objectFrame)
    emit.const(Registers.I1, slot)
    emit.arrayPut(ArrayKind.Object, register, Registers.SECOND_OBJECT, Registers.I1)
}

private fun LowerContext.loadFrameArray() {
    emit.invoke(FRAME, Registers.CONTEXT)
    emit.moveResultObject(Registers.OBJECT)
}

private fun hasSingleHome(homes: Int): Boolean {
    return homes.countOneBits() == 1
}

internal fun mixedSlots(
    frameSlots: Int,
    registers: Registers,
    homes: RegisterHomes?,
): SlotSet {
    return SlotSet.of(frameSlots) { slot -> homes != null && registers.holds(slot) && !hasSingleHome(homes.mask(slot)) }
}

private fun LowerContext.spill(
    slot: Int,
    kind: Byte,
) {
    if (kind == SlotKindFlow.OBJECT) {
        emit.moveObject(Registers.THIRD_OBJECT, registers.home(slot, kind, position))
        return spillReference(slot, Registers.THIRD_OBJECT)
    }
    loadEncoded(Registers.W0, slot, kind)
    frameIndex(Registers.I2, slot)
    emit.arrayPut(ArrayKind.Wide, Registers.W0, Registers.OBJECT, Registers.I2)
}

internal fun LowerContext.saveMixed(
    chunk: Chunk,
    saves: SlotSet,
) {

    var framed = false
    for (slot in (saves intersect chunk.mixed).toList()) {

        val kind = spillKind(kinds.state(slot), kinds.pin(slot), registers.heldMask(slot))
        if (kind == SlotKindFlow.NONE || !registers.holds(slot, kind)) {
            continue
        }

        if (!framed) {
            loadFrameArray()
            framed = true
        }
        spill(slot, kind)
    }
}

internal fun spillKind(
    current: Byte,
    pin: Byte,
    held: Int,
): Byte {
    return when {
        current == SlotKindFlow.OBJECT -> current
        pin != SlotKindFlow.UNDEFINED && current != SlotKindFlow.UNDEFINED && current != SlotKindFlow.CONFLICT -> pin
        SlotKindFlow.definite(current) -> current
        current == SlotKindFlow.ANY_NARROW -> anyHome(held, SlotKindFlow.LONG)
        current == SlotKindFlow.ANY_WIDE -> anyHome(held and WIDE_HOMES, SlotKindFlow.LONG)
        else -> SlotKindFlow.NONE
    }
}

private val WIDE_HOMES = SlotKindFlow.homeBit(SlotKindFlow.LONG) or SlotKindFlow.homeBit(SlotKindFlow.DOUBLE)

private fun LowerContext.lowerExits(chunk: Chunk) {

    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    for (target in chunk.exits) {
        val saves = chunk.paths.saves.getValue(target)
        emit.place(exitLabel(target))
        kinds.moveTo(target)
        saveMixed(chunk, saves)
        emit.const(Registers.I0, chunk.continuation(target))
        emit.gotoLabel(saveLabel(saves - chunk.mixed))
    }

    saveLabels.forEach { (saves, label) ->
        emit.place(label)
        saveSingleHome(saves)
        emit.returnValue(Registers.I0)
    }
}

private fun LowerContext.saveSingleHome(saves: SlotSet) {

    var framed = false
    for (slot in saves.toList()) {

        val held = registers.heldMask(slot)
        val kind = if (held == SlotKindFlow.homeBit(SlotKindFlow.OBJECT)) SlotKindFlow.OBJECT else anyHome(held, SlotKindFlow.LONG)
        check(kind != SlotKindFlow.NONE)

        if (!framed && kind != SlotKindFlow.OBJECT) {
            loadFrameArray()
            framed = true
        }
        spill(slot, kind)
    }
}
