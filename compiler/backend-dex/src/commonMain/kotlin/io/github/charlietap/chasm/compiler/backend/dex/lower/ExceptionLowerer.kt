package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.CREATE_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.PENDING_EXCEPTION_TAG
import io.github.charlietap.chasm.compiler.backend.abi.RAISE_UNWINDING
import io.github.charlietap.chasm.compiler.backend.abi.RETHROW_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.TAKE_MANAGED_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.THROW_EXCEPTION
import io.github.charlietap.chasm.compiler.backend.abi.UNWINDING_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_REFERENCES
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_WORDS
import io.github.charlietap.chasm.compiler.backend.function.CatchPlans
import io.github.charlietap.chasm.compiler.backend.function.HandlerEdge
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.dexter.ArrayKind
import io.github.charlietap.dexter.Cond
import io.github.charlietap.dexter.Label

private const val OBJECT_ARRAY = "[Ljava/lang/Object;"

internal fun LowerContext.lowerThrow(
    instruction: ControlInstruction.Throw,
) {
    throwManaged(instruction)
}

internal fun LowerContext.lowerThrowRef(
    instruction: ControlInstruction.ThrowRefS,
) {
    loadReference(Registers.OBJECT, instruction.exceptionSlot)
    emit.invoke(RETHROW_EXCEPTION, Registers.CONTEXT, Registers.OBJECT)
    emit.gotoLabel(unwindTarget())
}

private fun LowerContext.throwManaged(
    instruction: ControlInstruction.Throw,
) {

    val local = if (chunk == null) facts.plan.catches.localHandler(position) else CatchPlans.NO_HANDLER
    val handler = if (local == CatchPlans.NO_HANDLER) null else facts.plan.edges.handlers[local]
    if (handler != null && handler.tag == null && !handler.carriesException) {
        return emit.gotoLabel(label(handler.target))
    }

    val fields = declarations.tagFieldTypes(instruction.exceptionTag)
    val references = fields.any { type -> type is ValueType.Reference }
    newLanes(fields.size, words = fields.any { type -> type !is ValueType.Reference }, references = references)

    fields.forEachIndexed { index, type ->
        val slot = instruction.firstPayloadSlot + index
        emit.const(Registers.I1, index)
        if (type is ValueType.Reference) {
            loadReference(Registers.OBJECT, slot)
            emit.arrayPut(ArrayKind.Object, Registers.OBJECT, Registers.THIRD_OBJECT, Registers.I1)
        } else {
            loadWide(Registers.W0, slot)
            emit.arrayPut(ArrayKind.Wide, Registers.W0, Registers.SECOND_OBJECT, Registers.I1)
        }
    }

    loadBoundInt(Registers.I0, Resource.TagAddress(instruction.exceptionTag.index))
    if (handler == null) {
        emit.invoke(THROW_EXCEPTION, Registers.CONTEXT, Registers.I0, Registers.SECOND_OBJECT, Registers.THIRD_OBJECT)
        return emit.gotoLabel(unwindTarget())
    }

    emit.invoke(CREATE_EXCEPTION, Registers.CONTEXT, Registers.I0, Registers.SECOND_OBJECT, Registers.THIRD_OBJECT)
    emit.moveResultObject(Registers.OBJECT)
    deliverException(handler)
}

internal fun LowerContext.unwindCheck() {
    emit.getField(Registers.I0, Registers.CONTEXT, CONTEXT_TYPE, UNWINDING_FIELD, "Z")
    if (worker.effects.usesExceptions) {
        emit.branchZero(Cond.Ne, Registers.I0, unwindTarget())
    } else {
        val done = emit.freshLabel()
        emit.branchZero(Cond.Eq, Registers.I0, done)
        emit.invoke(RAISE_UNWINDING, Registers.CONTEXT)
        emit.place(done)
    }
}

internal fun LowerContext.protects(
    position: Int,
): Boolean = regionAt(position) >= 0

private fun LowerContext.unwindTarget(): Label {
    val region = regionAt(position)
    return if (region < 0) propagation() else matcher(region)
}

private fun LowerContext.matcher(region: Int): Label {
    if (matchers.add(region)) matcherOrder += region
    return matcherLabels[region]
}

private fun LowerContext.propagation(): Label {
    propagates = true
    return propagationLabel
}

internal fun LowerContext.lowerExceptionHandling() {
    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    var emitted = 0
    while (emitted < matcherOrder.size) {
        lowerMatcher(matcherOrder[emitted])
        emitted++
    }
    if (propagates) lowerPropagation()
}

private fun LowerContext.lowerMatcher(
    region: Int,
) {
    emit.place(matcherLabels[region])
    refreshMemory()
    lowerManagedMatcher(region)
}

private fun LowerContext.lowerManagedMatcher(
    region: Int,
) {

    val edges = facts.plan.edges
    emit.invoke(PENDING_EXCEPTION_TAG, Registers.CONTEXT)
    emit.moveResult(Registers.I0)

    edges.forEachRegionHandler(region) { handler ->

        val next = emit.freshLabel()
        val tag = handler.tag
        if (tag != null) {
            loadBoundInt(Registers.I1, Resource.TagAddress(tag.index))
            emit.branchCompare(Cond.Ne, Registers.I0, Registers.I1, next)
        }

        emit.invoke(TAKE_MANAGED_EXCEPTION, Registers.CONTEXT)
        emit.moveResultObject(Registers.OBJECT)
        deliverException(handler)
        emit.place(next)
    }

    val parent = edges.parent(region)
    emit.gotoLabel(if (parent < 0) propagation() else matcher(parent))
}

private fun LowerContext.deliverException(
    handler: HandlerEdge,
) {

    if (handler.carriesException) {
        emit.moveObject(registers.home(handler.referenceSlot, SlotKindFlow.OBJECT, position), Registers.OBJECT)
    }

    val slots = handler.payloadSlots
    val kinds = handler.payloadKinds
    if (slots.isNotEmpty()) {
        emit.getField(Registers.SECOND_OBJECT, Registers.OBJECT, WASM_EXCEPTION_TYPE, WASM_EXCEPTION_WORDS, "[J")
        emit.getField(Registers.THIRD_OBJECT, Registers.OBJECT, WASM_EXCEPTION_TYPE, WASM_EXCEPTION_REFERENCES, OBJECT_ARRAY)
    }
    slots.forEachIndexed { field, slot ->
        emit.const(Registers.I1, field)
        if (kinds[field] == SlotKindFlow.OBJECT) {
            emit.arrayGet(ArrayKind.Object, Registers.OBJECT, Registers.THIRD_OBJECT, Registers.I1)
            emit.moveObject(registers.home(slot, SlotKindFlow.OBJECT, position), Registers.OBJECT)
        } else {
            emit.arrayGet(ArrayKind.Wide, Registers.W0, Registers.SECOND_OBJECT, Registers.I1)
            storeEncoded(slot, this.kinds.representation(slot, kinds[field]), Registers.W0)
        }
    }

    emit.gotoLabel(label(handler.target))
}

private fun LowerContext.lowerPropagation() {
    emit.place(propagationLabel)
    emit.const(Registers.I0, 1)
    emit.putField(Registers.I0, Registers.CONTEXT, CONTEXT_TYPE, UNWINDING_FIELD, "Z")
    returnAnything()
}
