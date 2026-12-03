package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.NULL_REFERENCE
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind

internal fun LowerContext.pushInt(
    operand: Operand,
) {
    when (operand) {
        is Operand.Immediate -> emit.int(operand.bits.toInt())
        is Operand.Slot -> {
            val local = locals.slot(operand.slot)
            when (locals.kind(operand.slot)) {
                SlotKindFlow.INT -> emit.load(LocalKind.Int, local)
                SlotKindFlow.FLOAT -> {
                    emit.load(LocalKind.Float, local)
                    emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
                }
                SlotKindFlow.DOUBLE -> {
                    emit.load(LocalKind.Double, local)
                    emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
                    emit.insn(Instruction.LongToInt)
                }
                else -> {
                    emit.load(LocalKind.Long, local)
                    emit.insn(Instruction.LongToInt)
                }
            }
        }
    }
}

internal fun LowerContext.pushLong(
    operand: Operand,
) {
    when (operand) {
        is Operand.Immediate -> emit.long(operand.bits)
        is Operand.Slot -> {
            val local = locals.slot(operand.slot)
            when (locals.kind(operand.slot)) {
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
        }
    }
}

internal fun LowerContext.pushFloat(
    operand: Operand,
) {
    if (operand is Operand.Immediate) return emit.float(operand.bits.toInt())
    val float = floatHome((operand as Operand.Slot).slot)
    if (float >= 0) return emit.load(LocalKind.Float, float)
    pushInt(operand)
    emit.invokeStatic(INT_BITS_TO_FLOAT)
}

internal fun LowerContext.pushDouble(
    operand: Operand,
) {
    if (operand is Operand.Immediate) return emit.double(operand.bits)
    val double = doubleHome((operand as Operand.Slot).slot)
    if (double >= 0) return emit.load(LocalKind.Double, double)
    pushLong(operand)
    emit.invokeStatic(LONG_BITS_TO_DOUBLE)
}

private fun LowerContext.floatHome(
    slot: Int,
): Int =
    if (locals.kind(slot) == SlotKindFlow.FLOAT) locals.slot(slot) else locals.floatShadow(slot)

private fun LowerContext.doubleHome(
    slot: Int,
): Int =
    if (locals.kind(slot) == SlotKindFlow.DOUBLE) locals.slot(slot) else locals.doubleShadow(slot)

internal fun LowerContext.refreshShadows(
    slot: Int,
) {
    val float = locals.floatShadow(slot)
    if (float >= 0) {
        pushInt(Operand.Slot(slot))
        emit.invokeStatic(INT_BITS_TO_FLOAT)
        emit.store(LocalKind.Float, float)
    }
    val double = locals.doubleShadow(slot)
    if (double >= 0) {
        pushLong(Operand.Slot(slot))
        emit.invokeStatic(LONG_BITS_TO_DOUBLE)
        emit.store(LocalKind.Double, double)
    }
}

internal fun LowerContext.initializeShadows(
    slot: Int,
    bits: Long,
) {
    val float = locals.floatShadow(slot)
    if (float >= 0) {
        emit.float(bits.toInt())
        emit.store(LocalKind.Float, float)
    }
    val double = locals.doubleShadow(slot)
    if (double >= 0) {
        emit.double(bits)
        emit.store(LocalKind.Double, double)
    }
}

internal fun LowerContext.push(
    type: NumberType,
    operand: Operand,
) = when (type) {
    NumberType.I32 -> pushInt(operand)
    NumberType.I64 -> pushLong(operand)
    NumberType.F32 -> pushFloat(operand)
    NumberType.F64 -> pushDouble(operand)
    else -> throw Unsupported("$type values")
}

internal fun LowerContext.storeInt(
    slot: Int,
) {
    storeOwnInt(slot)
    refreshShadows(slot)
}

internal fun LowerContext.storeLong(
    slot: Int,
) {
    storeOwnLong(slot)
    refreshShadows(slot)
}

private fun LowerContext.storeOwnInt(
    slot: Int,
) {
    val local = locals.slot(slot)
    when (locals.kind(slot)) {
        SlotKindFlow.INT -> {
            emit.store(LocalKind.Int, local)
        }
        SlotKindFlow.FLOAT -> {
            emit.invokeStatic(INT_BITS_TO_FLOAT)
            emit.store(LocalKind.Float, local)
        }
        else -> {
            emit.insn(Instruction.IntToLong)
            storeOwnLong(slot)
        }
    }
}

private fun LowerContext.storeOwnLong(
    slot: Int,
) {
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
}

internal fun LowerContext.pushObject(
    operand: Operand,
) {
    when (operand) {
        is Operand.Immediate -> emit.insn(Instruction.PushNull)
        is Operand.Slot -> emit.load(LocalKind.Reference, locals.objectSlot(operand.slot))
    }
}

internal fun LowerContext.storeObject(
    slot: Int,
) = emit.store(LocalKind.Reference, locals.objectSlot(slot))

internal fun LowerContext.pushReceiver(
    slot: Int,
    owner: String,
    provenNonNull: Boolean = false,
) = pushCheckedReceiver(locals.objectSlot(slot), owner, provenNonNull)

internal fun LowerContext.pushCheckedReceiver(
    local: Int,
    owner: String,
    provenNonNull: Boolean = false,
) {
    if (!provenNonNull) {
        emit.load(LocalKind.Reference, local)
        emit.branch(Condition.Null, trapLabel(NULL_REFERENCE))
    }
    emit.load(LocalKind.Reference, local)
    emit.checkCast(owner)
}

internal fun LowerContext.storeFloat(
    slot: Int,
) {
    if (locals.kind(slot) == SlotKindFlow.FLOAT) {
        return emit.store(LocalKind.Float, locals.slot(slot))
    }
    val shadow = locals.floatShadow(slot)
    if (shadow >= 0) {
        emit.insn(Instruction.Dup)
        emit.store(LocalKind.Float, shadow)
    }
    emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
    storeOwnInt(slot)
}

internal fun LowerContext.storeDouble(
    slot: Int,
) {
    if (locals.kind(slot) == SlotKindFlow.DOUBLE) return emit.store(LocalKind.Double, locals.slot(slot))
    val shadow = locals.doubleShadow(slot)
    if (shadow >= 0) {
        emit.insn(Instruction.Dup2)
        emit.store(LocalKind.Double, shadow)
    }
    emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    storeOwnLong(slot)
}

internal fun LowerContext.store(
    type: NumberType,
    slot: Int,
) = when (type) {
    NumberType.I32 -> storeInt(slot)
    NumberType.I64 -> storeLong(slot)
    NumberType.F32 -> storeFloat(slot)
    NumberType.F64 -> storeDouble(slot)
    else -> throw Unsupported("$type values")
}

internal fun LowerContext.copyToSlot(
    destination: Int,
    source: Operand,
) {
    if (source is Operand.Slot && source.slot == destination) return
    val kind = copiedKind(destination)
    if (copiesObject(destination, source, kind)) {
        pushObject(source)
        storeObject(destination)
    }
    if (copiesNumber(destination, source, kind)) {
        copyNumber(destination, source)
    }
}

private fun LowerContext.copyNumber(
    destination: Int,
    source: Operand,
) {
    copyOwn(destination, source)
    if (source !is Operand.Slot) return
    val float = locals.floatShadow(destination)
    val sourceFloat = floatHome(source.slot)
    if (float >= 0 && sourceFloat >= 0) {
        emit.load(LocalKind.Float, sourceFloat)
        emit.store(LocalKind.Float, float)
    }
    val double = locals.doubleShadow(destination)
    val sourceDouble = doubleHome(source.slot)
    if (double >= 0 && sourceDouble >= 0) {
        emit.load(LocalKind.Double, sourceDouble)
        emit.store(LocalKind.Double, double)
    }
}

private fun LowerContext.copyOwn(
    destination: Int,
    source: Operand,
) {
    if (source is Operand.Slot) {
        val kind = locals.kind(source.slot)
        if (kind == locals.kind(destination)) {
            when (kind) {
                SlotKindFlow.INT -> {
                    emit.load(LocalKind.Int, locals.slot(source.slot))
                    storeInt(destination)
                    return
                }
                SlotKindFlow.FLOAT -> {
                    emit.load(LocalKind.Float, locals.slot(source.slot))
                    storeFloat(destination)
                    return
                }
                SlotKindFlow.DOUBLE -> {
                    emit.load(LocalKind.Double, locals.slot(source.slot))
                    storeDouble(destination)
                    return
                }
            }
        }
    }
    if (locals.kind(destination) == SlotKindFlow.FLOAT && source is Operand.Immediate) {
        pushFloat(source)
        storeFloat(destination)
        return
    }
    pushCopySource(destination, source)
    storeCopyDestination(destination)
}

internal fun LowerContext.parallelCopy(
    sources: List<Operand>,
    destinations: List<Int>,
) {

    val kinds = destinations.map { destination -> copiedKind(destination) }
    val moves = sources.indices.filter { index ->
        val source = sources[index]
        !(source is Operand.Slot && source.slot == destinations[index]) && kinds[index] != SlotKindFlow.UNDEFINED
    }
    if (moves.size == 1) return copyToSlot(destinations[moves[0]], sources[moves[0]])

    moves.forEach { index ->
        val destination = destinations[index]
        val source = sources[index]
        if (copiesNumber(destination, source, kinds[index])) {
            pushCopySource(destination, source)
        }
        if (copiesObject(destination, source, kinds[index])) {
            pushObject(source)
        }
    }
    moves.asReversed().forEach { index ->
        val destination = destinations[index]
        val source = sources[index]
        if (copiesObject(destination, source, kinds[index])) {
            storeObject(destination)
        }
        if (copiesNumber(destination, source, kinds[index])) {
            storeCopyDestination(destination)
        }
    }
}

private fun LowerContext.copiedKind(
    destination: Int,
): Byte {

    if (position == LowerContext.PROLOGUE) {
        return slotKindFlow.entryKind(destination)
    }

    val kind = slotKindFlow.written(position, destination)
    check(kind != SlotKindFlow.NONE) { "slot $destination is not written at $position" }

    return kind
}

private fun LowerContext.copiesObject(
    destination: Int,
    source: Operand,
    kind: Byte,
): Boolean {
    return when (kind) {
        SlotKindFlow.UNDEFINED -> false
        SlotKindFlow.OBJECT -> true
        SlotKindFlow.CONFLICT -> locals.holdsObject(destination) && (source !is Operand.Slot || locals.holdsObject(source.slot))
        else -> source is Operand.Immediate && !locals.holdsNumber(destination)
    }
}

private fun LowerContext.copiesNumber(
    destination: Int,
    source: Operand,
    kind: Byte,
): Boolean {
    return when (kind) {
        SlotKindFlow.UNDEFINED, SlotKindFlow.OBJECT -> false
        SlotKindFlow.CONFLICT -> locals.holdsNumber(destination) && (source !is Operand.Slot || locals.holdsNumber(source.slot))
        else -> source is Operand.Slot || locals.holdsNumber(destination)
    }
}

private fun LowerContext.pushCopySource(
    destination: Int,
    source: Operand,
) {
    if (locals.kind(destination) == SlotKindFlow.INT) {
        pushInt(source)
    } else {
        pushLong(source)
    }
}

private fun LowerContext.storeCopyDestination(destination: Int) {
    if (locals.kind(destination) == SlotKindFlow.INT) {
        storeInt(destination)
    } else {
        storeLong(destination)
    }
}

internal fun LowerContext.transfer(
    sources: List<Operand>,
    destinationBase: Int,
) =
    parallelCopy(sources, sources.indices.map { destinationBase + it })
