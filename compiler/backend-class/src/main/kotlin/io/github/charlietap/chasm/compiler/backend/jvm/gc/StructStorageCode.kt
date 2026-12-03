package io.github.charlietap.chasm.compiler.backend.jvm.gc

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.SPILLED_INTS_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.SPILLED_REFERENCES_FIELD
import io.github.charlietap.chasm.compiler.backend.analysis.gc.FieldStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.Lane
import io.github.charlietap.chasm.compiler.backend.analysis.gc.LaneKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructStorage
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.LocalKind

internal inline fun Emitter.allocateStruct(
    storage: StructStorage,
    pushRtt: () -> Unit,
) {

    val owner = storage.className
    val lanes = storage.fields.flatMap { field -> field.lanes }
    val spilledInts = lanes.count { lane -> lane.spilled && lane.kind == LaneKind.INT }
    val spilledReferences = lanes.count { lane -> lane.spilled && lane.kind == LaneKind.REFERENCE }

    new(owner)
    insn(Instruction.Dup)
    pushRtt()
    invokeSpecial(MethodRef(owner, CONSTRUCTOR, listOf(RTT_TYPE), "V"))

    if (spilledInts > 0) {
        insn(Instruction.Dup)
        int(spilledInts)
        newArray(JvmType.Int)
        putField(RuntimeField(owner, SPILLED_INTS_FIELD, SPILLED_INTS_TYPE))
    }
    if (spilledReferences > 0) {
        insn(Instruction.Dup)
        int(spilledReferences)
        newObjectArray()
        putField(RuntimeField(owner, SPILLED_REFERENCES_FIELD, SPILLED_REFERENCES_TYPE))
    }
}

internal inline fun Emitter.putField(
    plans: StoragePlans,
    storage: StructStorage,
    field: FieldStorage,
    wideLocal: Int,
    pushValue: () -> Unit,
) {

    val lanes = field.lanes
    if (lanes.size == 2) {
        pushValue()
        store(LocalKind.Long, wideLocal)
        insn(Instruction.Dup)
        putLane(plans, storage, lanes[0]) {
            load(LocalKind.Long, wideLocal)
            insn(Instruction.LongToInt)
        }
        putLane(plans, storage, lanes[1]) {
            load(LocalKind.Long, wideLocal)
            int(HALF_BITS)
            insn(Instruction.UshrLong)
            insn(Instruction.LongToInt)
        }
        return
    }

    val lane = lanes.single()
    putLane(plans, storage, lane) {
        pushValue()
        if (lane.kind == LaneKind.INT) {
            maskPacked(field.type)
        }
    }
}

internal inline fun Emitter.putLane(
    plans: StoragePlans,
    storage: StructStorage,
    lane: Lane,
    pushValue: () -> Unit,
) {

    val owner = plans.laneOwner(storage, lane)
    when {
        lane.spilled && lane.kind == LaneKind.INT -> {
            getField(RuntimeField(owner, SPILLED_INTS_FIELD, SPILLED_INTS_TYPE))
            int(lane.index)
            pushValue()
            insn(Instruction.ArrayStoreInt)
        }
        lane.spilled -> {
            getField(RuntimeField(owner, SPILLED_REFERENCES_FIELD, SPILLED_REFERENCES_TYPE))
            int(lane.index)
            pushValue()
            insn(Instruction.ArrayStoreReference)
        }
        lane.kind == LaneKind.INT -> {
            pushValue()
            putField(RuntimeField(owner, lane.fieldName(), "I"))
        }
        else -> {
            pushValue()
            putField(RuntimeField(owner, lane.fieldName(), OBJECT_TYPE))
        }
    }
}

internal fun Emitter.getLane(
    plans: StoragePlans,
    storage: StructStorage,
    lane: Lane,
) {

    val owner = plans.laneOwner(storage, lane)
    when {
        lane.spilled && lane.kind == LaneKind.INT -> {
            getField(RuntimeField(owner, SPILLED_INTS_FIELD, SPILLED_INTS_TYPE))
            int(lane.index)
            insn(Instruction.ArrayLoadInt)
        }
        lane.spilled -> {
            getField(RuntimeField(owner, SPILLED_REFERENCES_FIELD, SPILLED_REFERENCES_TYPE))
            int(lane.index)
            insn(Instruction.ArrayLoadReference)
        }
        lane.kind == LaneKind.INT -> getField(RuntimeField(owner, lane.fieldName(), "I"))
        else -> getField(RuntimeField(owner, lane.fieldName(), OBJECT_TYPE))
    }
}

internal fun Emitter.maskPacked(type: FieldType) {
    when ((type.storageType as? StorageType.Packed)?.type) {
        PackedType.I8 -> {
            int(BYTE_MASK)
            insn(Instruction.AndInt)
        }
        PackedType.I16 -> {
            int(CHAR_MASK)
            insn(Instruction.AndInt)
        }
        null -> Unit
    }
}

internal const val SPILLED_INTS_TYPE = "[I"

internal const val SPILLED_REFERENCES_TYPE = "[Ljava/lang/Object;"

internal const val HALF_BITS = 32

internal const val BYTE_MASK = 0xFF

internal const val CHAR_MASK = 0xFFFF

internal const val CONSTRUCTOR = "<init>"
