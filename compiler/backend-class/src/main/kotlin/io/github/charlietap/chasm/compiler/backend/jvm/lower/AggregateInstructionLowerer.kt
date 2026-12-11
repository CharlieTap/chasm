package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.ALLOCATION_REMAINING
import io.github.charlietap.chasm.compiler.backend.abi.ARRAY_LENGTH
import io.github.charlietap.chasm.compiler.backend.abi.ARRAY_OUT_OF_BOUNDS
import io.github.charlietap.chasm.compiler.backend.abi.CAST_FAILED
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_ARRAY_LENGTH_WITHIN
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_DATA_RANGE
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_ELEMENT_RANGE
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_ALLOCATION
import io.github.charlietap.chasm.compiler.backend.abi.COPY_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.COPY_DATA
import io.github.charlietap.chasm.compiler.backend.abi.COPY_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.GUEST_HEAP_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.I31
import io.github.charlietap.chasm.compiler.backend.abi.I31_CONSTRUCTOR
import io.github.charlietap.chasm.compiler.backend.abi.I31_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.I31_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.INIT_ARRAY_DATA
import io.github.charlietap.chasm.compiler.backend.abi.INIT_ARRAY_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.STORAGE_ARRAY_DATA_FIELD
import io.github.charlietap.chasm.compiler.backend.analysis.form.AggregateForm
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.slot
import io.github.charlietap.chasm.compiler.backend.analysis.gc.FieldStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.LaneKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.arrayElementKind
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.jvm.gc.BYTE_MASK
import io.github.charlietap.chasm.compiler.backend.jvm.gc.HALF_BITS
import io.github.charlietap.chasm.compiler.backend.jvm.gc.StorageElement
import io.github.charlietap.chasm.compiler.backend.jvm.gc.allocateStruct
import io.github.charlietap.chasm.compiler.backend.jvm.gc.getLane
import io.github.charlietap.chasm.compiler.backend.jvm.gc.putField
import io.github.charlietap.chasm.compiler.backend.jvm.gc.storageElement
import io.github.charlietap.chasm.runtime.execution.ARRAY_OVERHEAD
import io.github.charlietap.chasm.runtime.execution.I31_BYTES
import io.github.charlietap.chasm.runtime.execution.arrayBytes
import io.github.charlietap.chasm.runtime.execution.maximumArrayLength
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind

internal fun lowerAggregateInstruction(
    context: LowerContext,
) {
    when (val form = context.facts.plan.aggregates.form(context.position)) {
        is AggregateForm.StructNew -> context.structNew(form.type, form.firstFieldSlot, form.destination)
        is AggregateForm.StructGet -> context.structGet(form.address, form.type, form.field, form.destination, extension(form.signed), context.receiverProven())
        is AggregateForm.StructSet -> context.structSet(form.address, form.type, form.field, form.value)
        is AggregateForm.RefCastStructGet -> context.refCastStructGet(form.reference, form.typeTest, form.type, form.field, form.destination)
        is AggregateForm.StructGetStructGet -> context.structGetStructGet(form.instruction)
        is AggregateForm.LocalSetStructGet -> {
            context.copyToSlot(form.local, slot(form.source))
            context.structGet(form.source, form.type, form.field, form.destination, Extension.None, context.receiverProven())
        }
        is AggregateForm.ArrayNew -> context.arrayNew(form.type, form.size, form.value, form.destination)
        is AggregateForm.ArrayNewFixed -> context.arrayNewFixed(form.type, form.firstElementSlot, form.size, form.destination)
        is AggregateForm.ArrayGet -> context.arrayGet(form.address, form.type, form.index, form.destination, extension(form.signed))
        is AggregateForm.ArraySet -> context.arraySet(form.address, form.type, form.index, form.value)
        is AggregateForm.ArrayLen -> context.arrayLen(form.address, form.element, form.destination)
        is AggregateForm.RefI31 -> context.refI31(form.value, form.destination)
        is AggregateForm.I31Get -> context.i31Get(form.value, form.destination, form.signed)
        is AggregateForm.ConvertReference -> context.copyToSlot(form.destination, slot(form.source))
        is AggregateForm.ArrayCopy -> context.arrayCopy(form.destinationAddress, form.destinationOffset, form.sourceAddress, form.sourceOffset, form.count)
        is AggregateForm.ArrayFill -> context.arrayFill(form.address, form.type, form.offset, form.value, form.count)
        is AggregateForm.ArrayNewData -> context.arrayNewData(form.type, form.data, form.fieldWidth, form.sourceOffset, form.length, form.destination)
        is AggregateForm.ArrayNewElements -> context.arrayNewElement(form.type, form.element, form.sourceOffset, form.length, form.destination)
        is AggregateForm.ArrayInitData -> context.arrayInitData(form.address, form.destinationOffset, form.data, form.sourceOffset, form.count, form.fieldWidth)
        is AggregateForm.ArrayInitElements -> context.arrayInitElement(form.address, form.destinationOffset, form.element, form.sourceOffset, form.count)
    }
}

private fun extension(signed: Boolean?): Extension {
    return when (signed) {
        null -> Extension.None
        true -> Extension.Signed
        false -> Extension.Unsigned
    }
}

private fun LowerContext.receiverProven(): Boolean {
    return facts.plan.aggregates.receiverProvenNonNull(position)
}

private fun LowerContext.structNew(
    type: TypeIndex,
    firstFieldSlot: Int?,
    destination: Int,
) {

    val storage = module.storagePlans.struct(type.index)
    chargeAllocation(module.structSizes.bytes(storage).toLong())

    emit.allocateStruct(storage) {
        pushResource(Resource.Rtt(type.index))
    }

    if (firstFieldSlot != null) {
        storage.fields.forEachIndexed { index, field ->
            emit.insn(Instruction.Dup)
            putField(storage, field, slot(firstFieldSlot + index))
        }
    }

    storeObject(destination)
}

private fun LowerContext.structGet(
    addressSlot: Int,
    type: TypeIndex,
    fieldIndex: Int,
    destination: Int,
    extension: Extension,
    receiverProvenNonNull: Boolean = false,
) {
    val storage = module.storagePlans.struct(type.index)
    readField(locals.objectSlot(addressSlot), storage, storage.fields[fieldIndex], destination, extension, receiverProvenNonNull)
}

private fun LowerContext.structSet(
    addressSlot: Int,
    type: TypeIndex,
    fieldIndex: Int,
    value: Operand,
) {

    val storage = module.storagePlans.struct(type.index)

    pushReceiver(addressSlot, storage.className, receiverProven())
    putField(storage, storage.fields[fieldIndex], value)
}

private fun LowerContext.refCastStructGet(
    referenceSlot: Int,
    typeTest: ReferenceType,
    type: TypeIndex,
    fieldIndex: Int,
    destination: Int,
) {

    val matches = emit.label()
    branchOnType(slot(referenceSlot), typeTest, matches)
    trap(CAST_FAILED)
    emit.place(matches)

    enterFusedPart(1)
    structGet(referenceSlot, type, fieldIndex, destination, Extension.None)
}

private fun LowerContext.structGetStructGet(instruction: AggregateInstruction.StructGetStructGetS) {

    val first = module.storagePlans.struct(instruction.firstType.index)
    val lane = first.fields[instruction.firstFieldIndex].lanes.single()
    pushReceiver(instruction.addressSlot, first.className, receiverProven())
    emit.getLane(module.storagePlans, first, lane)
    emit.store(LocalKind.Reference, locals.scratchObject)

    enterFusedPart(1)
    val second = module.storagePlans.struct(instruction.secondType.index)
    readField(locals.scratchObject, second, second.fields[instruction.secondFieldIndex], instruction.destinationSlot, Extension.None)
}

private fun LowerContext.readField(
    receiver: Int,
    storage: StructStorage,
    field: FieldStorage,
    destination: Int,
    extension: Extension,
    receiverProvenNonNull: Boolean = false,
) {

    val lanes = field.lanes
    pushCheckedReceiver(receiver, storage.className, receiverProvenNonNull)

    if (lanes.size == 2) {
        emit.insn(Instruction.Dup)
        emit.getLane(module.storagePlans, storage, lanes[0])
        emit.insn(Instruction.IntToLong)
        emit.long(LOW_HALF)
        emit.insn(Instruction.AndLong)
        emit.store(LocalKind.Long, locals.scratchLong(0))
        emit.getLane(module.storagePlans, storage, lanes[1])
        emit.insn(Instruction.IntToLong)
        emit.int(HALF_BITS)
        emit.insn(Instruction.ShlLong)
        emit.load(LocalKind.Long, locals.scratchLong(0))
        emit.insn(Instruction.OrLong)
        storeLong(destination)
        return
    }

    val lane = lanes.single()
    emit.getLane(module.storagePlans, storage, lane)
    if (lane.kind == LaneKind.REFERENCE) {
        storeObject(destination)
        return
    }

    val packed = (field.type.storageType as? StorageType.Packed)?.type
    if (extension == Extension.Signed) {
        when (packed) {
            PackedType.I8 -> emit.insn(Instruction.IntToByte)
            PackedType.I16 -> emit.insn(Instruction.IntToShort)
            null -> Unit
        }
    }
    storeInt(destination)
}

private fun LowerContext.putField(
    storage: StructStorage,
    field: FieldStorage,
    value: Operand,
) {

    val lane = field.lanes.first()

    emit.putField(module.storagePlans, storage, field, locals.scratchLong(0)) {
        when {
            field.lanes.size == 2 -> pushLong(value)
            lane.kind == LaneKind.REFERENCE -> pushObject(value)
            else -> pushInt(value)
        }
    }
}

private fun LowerContext.chargeAllocation(bytes: Long) {

    val limit = module.gcHeapLimit ?: return

    if (bytes > limit) {
        emit.invokeStatic(GUEST_HEAP_EXHAUSTED)
        emit.insn(Instruction.Pop)
        return
    }

    pushAllocationMeter()
    emit.long(bytes)
    debitAllocationMeter()
}

private fun LowerContext.chargeArray(
    length: Operand,
    shift: Int,
) {

    val limit = module.gcHeapLimit
    if (limit != null && length is Operand.Immediate) {
        chargeImmediateArray(length.bits.toInt(), shift, limit)
        return
    }

    pushInt(length)
    emit.int(maximumArrayLength(shift, limit))
    emit.invokeStatic(CHECK_ARRAY_LENGTH_WITHIN)
    emit.store(LocalKind.Int, locals.scratchInt)

    if (limit == null) {
        return
    }

    pushAllocationMeter()
    emit.load(LocalKind.Int, locals.scratchInt)
    if (shift != 0) {
        emit.int(shift)
        emit.insn(Instruction.ShlInt)
    }
    emit.int(ARRAY_OVERHEAD)
    emit.insn(Instruction.AddInt)
    emit.insn(Instruction.IntToLong)
    debitAllocationMeter()
}

private fun LowerContext.chargeImmediateArray(
    length: Int,
    shift: Int,
    limit: Long,
) {

    if (length < 0 || length > maximumArrayLength(shift, limit)) {
        emit.invokeStatic(GUEST_HEAP_EXHAUSTED)
        emit.insn(Instruction.Pop)
    } else {
        chargeAllocation(arrayBytes(length, shift))
    }

    emit.int(length)
    emit.store(LocalKind.Int, locals.scratchInt)
}

private fun LowerContext.pushAllocationMeter() {
    pushContext()
    emit.getField(CONTEXT_ALLOCATION)
    emit.insn(Instruction.Dup)
    emit.getField(ALLOCATION_REMAINING)
}

private fun LowerContext.debitAllocationMeter() {
    emit.insn(Instruction.SubLong)
    emit.putField(ALLOCATION_REMAINING)
}

private fun LowerContext.arrayNew(
    type: TypeIndex,
    size: Operand,
    value: Operand?,
    destination: Int,
) {

    val storage = module.storagePlans.array(type.index)
    val element = arrayElement(type)
    val data = locals.storageArrayScratch(element.kind.arrayDescriptor)
    chargeArray(size, storage.elementShift)
    emit.load(LocalKind.Int, locals.scratchInt)
    newElements(element)
    emit.store(LocalKind.Reference, data)

    if (value != null && !(value is Operand.Immediate && value.bits == 0L)) {
        emit.load(LocalKind.Reference, data)
        pushElement(element, value)
        emit.invokeStatic(element.wholeFill)
    }

    wrapArray(type, storage.className, element, data, destination)
}

private fun LowerContext.arrayNewFixed(
    type: TypeIndex,
    firstElementSlot: Int,
    size: Int,
    destination: Int,
) {

    val storage = module.storagePlans.array(type.index)
    val element = arrayElement(type)
    val data = locals.storageArrayScratch(element.kind.arrayDescriptor)
    chargeAllocation(arrayBytes(size, storage.elementShift))
    emit.int(size)
    newElements(element)
    emit.store(LocalKind.Reference, data)

    for (index in 0 until size) {
        emit.load(LocalKind.Reference, data)
        emit.int(index)
        pushElement(element, slot(firstElementSlot + index))
        emit.insn(element.store)
    }

    wrapArray(type, storage.className, element, data, destination)
}

private fun LowerContext.arrayNewData(
    type: TypeIndex,
    dataIndex: Int,
    width: Int,
    offset: Operand,
    length: Operand,
    destination: Int,
) {

    val storage = module.storagePlans.array(type.index)
    val element = arrayElement(type)
    val data = locals.storageArrayScratch(element.kind.arrayDescriptor)

    pushResource(Resource.Data(dataIndex))
    pushInt(offset)
    pushInt(length)
    emit.int(width)
    emit.invokeStatic(CHECK_DATA_RANGE)

    chargeArray(length, storage.elementShift)
    emit.load(LocalKind.Int, locals.scratchInt)
    newElements(element)
    emit.store(LocalKind.Reference, data)

    pushResource(Resource.Data(dataIndex))
    pushInt(offset)
    emit.load(LocalKind.Reference, data)
    emit.int(0)
    emit.load(LocalKind.Int, locals.scratchInt)
    emit.invokeStatic(COPY_DATA)

    wrapArray(type, storage.className, element, data, destination)
}

private fun LowerContext.arrayNewElement(
    type: TypeIndex,
    segment: Int,
    offset: Operand,
    length: Operand,
    destination: Int,
) {

    val storage = module.storagePlans.array(type.index)
    val element = arrayElement(type)
    val data = locals.storageArrayScratch(element.kind.arrayDescriptor)

    pushResource(Resource.ReferenceSegment(segment))
    pushInt(offset)
    pushInt(length)
    emit.invokeStatic(CHECK_ELEMENT_RANGE)

    chargeArray(length, storage.elementShift)
    emit.load(LocalKind.Int, locals.scratchInt)
    newElements(element)
    emit.store(LocalKind.Reference, data)

    pushResource(Resource.ReferenceSegment(segment))
    pushInt(offset)
    emit.load(LocalKind.Reference, data)
    emit.int(0)
    emit.load(LocalKind.Int, locals.scratchInt)
    emit.invokeStatic(COPY_ELEMENTS)

    wrapArray(type, storage.className, element, data, destination)
}

private fun LowerContext.wrapArray(
    type: TypeIndex,
    className: String,
    element: StorageElement,
    data: Int,
    destination: Int,
) {
    emit.new(className)
    emit.insn(Instruction.Dup)
    pushResource(Resource.Rtt(type.index))
    emit.load(LocalKind.Reference, data)
    emit.invokeSpecial(MethodRef(className, CONSTRUCTOR, listOf(RTT_TYPE, element.kind.arrayDescriptor), "V"))
    storeObject(destination)
}

private fun LowerContext.arrayGet(
    addressSlot: Int,
    type: TypeIndex,
    index: Operand,
    destination: Int,
    extension: Extension,
) {

    val element = arrayElement(type)
    val data = checkedElements(addressSlot, type, element, index)
    emit.load(LocalKind.Reference, data)
    pushIndex(index)
    emit.insn(element.load)

    when (element) {
        StorageElement.LONG -> storeLong(destination)
        StorageElement.FLOAT -> storeFloat(destination)
        StorageElement.DOUBLE -> storeDouble(destination)
        StorageElement.REFERENCE -> storeObject(destination)
        StorageElement.BYTE, StorageElement.CHAR, StorageElement.INT -> {
            if (element == StorageElement.BYTE && extension == Extension.Unsigned) {
                emit.int(BYTE_MASK)
                emit.insn(Instruction.AndInt)
            }
            if (element == StorageElement.CHAR && extension == Extension.Signed) {
                emit.insn(Instruction.IntToShort)
            }
            storeInt(destination)
        }
    }
}

private fun LowerContext.arraySet(
    addressSlot: Int,
    type: TypeIndex,
    index: Operand,
    value: Operand,
) {

    val element = arrayElement(type)
    val data = checkedElements(addressSlot, type, element, index)
    emit.load(LocalKind.Reference, data)
    pushIndex(index)
    pushElement(element, value)
    emit.insn(element.store)
}

private fun LowerContext.checkedElements(
    addressSlot: Int,
    type: TypeIndex,
    element: StorageElement,
    index: Operand,
): Int {

    val className = module.storagePlans.array(type.index).className
    val data = locals.storageArrayScratch(element.kind.arrayDescriptor)
    pushReceiver(addressSlot, className, receiverProven())
    emit.getField(RuntimeField(className, STORAGE_ARRAY_DATA_FIELD, element.kind.arrayDescriptor))
    emit.store(LocalKind.Reference, data)
    if (index is Operand.Slot && locals.kind(index.slot) != SlotKindFlow.INT) {
        pushInt(index)
        emit.store(LocalKind.Int, locals.scratchInt)
    }
    if (facts.plan.aggregates.indexProvenInBounds(position)) {
        return data
    }

    val outOfBounds = trapLabel(ARRAY_OUT_OF_BOUNDS)
    if (index !is Operand.Immediate || index.bits.toInt() < 0) {
        pushIndex(index)
        emit.branch(Condition.Negative, outOfBounds)
    }
    pushIndex(index)
    emit.load(LocalKind.Reference, data)
    emit.insn(Instruction.ArrayLength)
    emit.branch(Condition.IntNotLess, outOfBounds)

    return data
}

private fun LowerContext.pushIndex(index: Operand) {
    if (index is Operand.Slot && locals.kind(index.slot) != SlotKindFlow.INT) {
        emit.load(LocalKind.Int, locals.scratchInt)
    } else {
        pushInt(index)
    }
}

private fun LowerContext.arrayLen(
    addressSlot: Int,
    element: ArrayElement?,
    destination: Int,
) {

    if (element == null) {
        pushReceiver(addressSlot, MANAGED_ARRAY, receiverProven())
        emit.invokeStatic(ARRAY_LENGTH)
        storeInt(destination)
        return
    }

    val kind = arrayElementKind(element)
    val className = module.storagePlans.array(kind).className
    pushReceiver(addressSlot, className, receiverProven())
    emit.getField(RuntimeField(className, STORAGE_ARRAY_DATA_FIELD, kind.arrayDescriptor))
    emit.insn(Instruction.ArrayLength)
    storeInt(destination)
}

private fun LowerContext.arrayCopy(
    destinationSlot: Int,
    destinationOffset: Operand,
    sourceSlot: Int,
    sourceOffset: Operand,
    count: Operand,
) {
    pushObject(slot(destinationSlot))
    pushInt(destinationOffset)
    pushObject(slot(sourceSlot))
    pushInt(sourceOffset)
    pushInt(count)
    emit.invokeStatic(COPY_ARRAY)
}

private fun LowerContext.arrayFill(
    addressSlot: Int,
    type: TypeIndex,
    offset: Operand,
    value: Operand,
    count: Operand,
) {

    val element = arrayElement(type)
    pushObject(slot(addressSlot))
    pushInt(offset)
    pushElement(element, value)
    pushInt(count)
    emit.invokeStatic(element.kind.rangeFill)
}

private fun LowerContext.arrayInitData(
    addressSlot: Int,
    destinationOffset: Operand,
    dataIndex: Int,
    sourceOffset: Operand,
    count: Operand,
    width: Int,
) {
    pushObject(slot(addressSlot))
    pushInt(destinationOffset)
    pushResource(Resource.Data(dataIndex))
    pushInt(sourceOffset)
    pushInt(count)
    emit.int(width)
    emit.invokeStatic(INIT_ARRAY_DATA)
}

private fun LowerContext.arrayInitElement(
    addressSlot: Int,
    destinationOffset: Operand,
    segment: Int,
    sourceOffset: Operand,
    count: Operand,
) {
    pushObject(slot(addressSlot))
    pushInt(destinationOffset)
    pushResource(Resource.ReferenceSegment(segment))
    pushInt(sourceOffset)
    pushInt(count)
    emit.invokeStatic(INIT_ARRAY_ELEMENTS)
}

private fun LowerContext.refI31(
    value: Operand,
    destination: Int,
) {

    if (module.gcHeapLimit == null) {
        pushInt(value)
        emit.invokeStatic(I31)
    } else {
        chargeAllocation(I31_BYTES)
        emit.new(I31_REFERENCE)
        emit.insn(Instruction.Dup)
        pushInt(value)
        emit.invokeSpecial(I31_CONSTRUCTOR)
    }

    storeObject(destination)
}

private fun LowerContext.i31Get(
    valueSlot: Int,
    destination: Int,
    signed: Boolean,
) {

    pushReceiver(valueSlot, I31_REFERENCE, receiverProven())
    emit.getField(I31_VALUE)

    if (signed) {
        emit.int(1)
        emit.insn(Instruction.ShlInt)
        emit.int(1)
        emit.insn(Instruction.ShrInt)
    }

    storeInt(destination)
}

private fun LowerContext.arrayElement(type: TypeIndex): StorageElement {
    return storageElement(declarations.arrayElement(type))
}

private fun LowerContext.pushElement(
    element: StorageElement,
    value: Operand,
) {
    when (element) {
        StorageElement.BYTE, StorageElement.CHAR, StorageElement.INT -> pushInt(value)
        StorageElement.LONG -> pushLong(value)
        StorageElement.FLOAT -> pushFloat(value)
        StorageElement.DOUBLE -> pushDouble(value)
        StorageElement.REFERENCE -> pushObject(value)
    }

    element.narrow(emit)
}

private fun LowerContext.newElements(element: StorageElement) {
    element.newArray(emit)
}

private enum class Extension {
    None,
    Signed,
    Unsigned,
}

private const val CONSTRUCTOR = "<init>"

private const val LOW_HALF = 0xFFFF_FFFFL
