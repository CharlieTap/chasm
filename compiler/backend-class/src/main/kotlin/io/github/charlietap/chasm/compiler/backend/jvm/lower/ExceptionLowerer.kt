package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.TagIndex
import io.github.charlietap.chasm.compiler.backend.abi.CLOSE_FRAME
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_UNWINDING
import io.github.charlietap.chasm.compiler.backend.abi.CREATE_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.EXCEPTION_REFERENCES
import io.github.charlietap.chasm.compiler.backend.abi.EXCEPTION_WORDS
import io.github.charlietap.chasm.compiler.backend.abi.PENDING_EXCEPTION_TAG
import io.github.charlietap.chasm.compiler.backend.abi.RAISE_UNWINDING
import io.github.charlietap.chasm.compiler.backend.abi.RETHROW_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.TAKE_MANAGED_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.THROW_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.form.slot
import io.github.charlietap.chasm.compiler.backend.function.CatchPlans
import io.github.charlietap.chasm.compiler.backend.function.HandlerEdge
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.jvm.abi.THROWABLE
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

private fun LowerContext.unwindTarget(
    position: Int,
): Label {
    val region = regionAt(position)
    return if (region < 0) propagation() else matcher(region)
}

internal fun LowerContext.unwindCheck() {
    pushContext()
    emit.getField(CONTEXT_UNWINDING)
    if (module.effects.usesExceptions) return emit.branch(Condition.NotZero, unwindTarget(position))
    val continued = emit.label()
    emit.branch(Condition.Zero, continued)
    pushContext()
    emit.invokeStatic(RAISE_UNWINDING)
    emit.place(continued)
}

internal fun LowerContext.lowerThrow(
    tag: TagIndex,
    firstPayloadSlot: Int,
) {

    val local = if (chunk == null) facts.plan.catches.localHandler(position) else CatchPlans.NO_HANDLER
    val handler = if (local == CatchPlans.NO_HANDLER) null else facts.plan.edges.handlers[local]
    if (handler != null && handler.tag == null && !handler.carriesException) {
        return emit.goto(label(handler.target))
    }

    val fields = declarations.tagFieldTypes(tag)
    newLanes(fields.size, references = fields.any { field -> field is ValueType.Reference })
    fields.forEachIndexed { index, field ->
        if (field is ValueType.Reference) {
            emit.load(LocalKind.Reference, locals.scratchReferences)
            emit.int(index)
            pushObject(slot(firstPayloadSlot + index))
            emit.insn(Instruction.ArrayStoreReference)
        } else {
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.int(index)
            pushLong(slot(firstPayloadSlot + index))
            emit.insn(Instruction.ArrayStoreLong)
        }
    }

    pushContext()
    pushResource(Resource.TagAddress(tag.index))
    emit.load(LocalKind.Reference, locals.scratchValues)
    emit.load(LocalKind.Reference, locals.scratchReferences)
    if (handler == null) {
        emit.invokeStatic(THROW_EXCEPTION)
        return emit.goto(unwindTarget(position))
    }

    emit.invokeStatic(CREATE_EXCEPTION)
    emit.store(LocalKind.Reference, locals.scratchObject)
    deliverException(handler)
}

internal fun LowerContext.lowerThrowRef(
    exceptionSlot: Int,
) {
    pushContext()
    pushObject(slot(exceptionSlot))
    emit.invokeStatic(RETHROW_EXCEPTION)
    emit.goto(unwindTarget(position))
}

internal fun LowerContext.lowerExceptionHandling() {
    val regions = function.exceptions?.regions.orEmpty()
    for (index in regions.indices.reversed()) {
        val region = regions[index]
        val start = maxOf(region.start.index, chunk?.start ?: 0)
        val end = minOf(region.end.index, chunk?.end ?: function.instructions.size)
        if ((start until end).none(facts.plan.edges::raises)) {
            continue
        }
        val pad = emit.label()
        val endLabel = if (chunk != null && end == chunk.end) chunk.endMarker else placement(end)
        emit.tryCatch(placement(start), endLabel, pad, THROWABLE)
        emit.place(pad, emit.frameType(THROWABLE))
        emit.invokeStatic(WASM_EXCEPTION)
        emit.insn(Instruction.Pop)
        pushContext()
        emit.load(LocalKind.Long, locals.stackSaved)
        emit.invokeStatic(CLOSE_FRAME)
        emit.goto(matcher(index))
    }
    var emitted = 0
    while (emitted < matcherOrder.size) {
        val region = matcherOrder[emitted]
        emitMatcher(region, matchers.getValue(region))
        emitted++
    }
    propagationLabel?.let { emitPropagation(it) }
}

private fun LowerContext.matcher(
    region: Int,
): Label = matchers.getOrPut(region) {
    matcherOrder += region
    emit.label()
}

private fun LowerContext.propagation(): Label = propagationLabel ?: emit.label().also { propagationLabel = it }

private fun LowerContext.emitMatcher(
    region: Int,
    entry: Label,
) {
    val edges = facts.plan.edges
    emit.place(entry)
    refreshMemory()
    pushContext()
    emit.invokeStatic(PENDING_EXCEPTION_TAG)
    emit.store(LocalKind.Int, locals.scratchInt)
    edges.forEachRegionHandler(region) { handler ->
        val next = emit.label()
        val tag = handler.tag
        if (tag != null) {
            emit.load(LocalKind.Int, locals.scratchInt)
            pushResource(Resource.TagAddress(tag.index))
            emit.branch(Condition.IntNotEqual, next)
        }
        pushContext()
        emit.invokeStatic(TAKE_MANAGED_EXCEPTION)
        emit.store(LocalKind.Reference, locals.scratchObject)
        deliverException(handler)
        emit.place(next)
    }
    val parent = edges.parent(region)
    emit.goto(if (parent < 0) propagation() else matcher(parent))
}

private fun LowerContext.deliverException(
    handler: HandlerEdge,
) {

    if (handler.carriesException) {
        emit.load(LocalKind.Reference, locals.scratchObject)
        storeObject(handler.referenceSlot)
    }
    handler.payloadSlots.forEachIndexed { field, slot ->
        emit.load(LocalKind.Reference, locals.scratchObject)
        emit.checkCast(WASM_EXCEPTION_TYPE)
        if (handler.payloadKinds[field] == SlotKindFlow.OBJECT) {
            emit.getField(EXCEPTION_REFERENCES)
            emit.int(field)
            emit.insn(Instruction.ArrayLoadReference)
            storeObject(slot)
        } else {
            emit.getField(EXCEPTION_WORDS)
            emit.int(field)
            emit.insn(Instruction.ArrayLoadLong)
            storeLong(slot)
        }
    }
    emit.goto(label(handler.target))
}

private fun LowerContext.emitPropagation(
    entry: Label,
) {
    emit.place(entry)
    pushContext()
    emit.int(1)
    emit.putField(CONTEXT_UNWINDING)
    returnNothing()
}
