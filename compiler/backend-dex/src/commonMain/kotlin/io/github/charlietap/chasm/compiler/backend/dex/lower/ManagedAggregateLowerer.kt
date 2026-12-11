package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.ALLOCATION_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.ALLOCATION_METER
import io.github.charlietap.chasm.compiler.backend.abi.ALLOCATION_REMAINING_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.ALLOCATION_REMAINING_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.ARRAY_LENGTH
import io.github.charlietap.chasm.compiler.backend.abi.CAST_FAILED
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_DATA_RANGE
import io.github.charlietap.chasm.compiler.backend.abi.CHECK_ELEMENT_RANGE
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.COPY_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.COPY_DATA
import io.github.charlietap.chasm.compiler.backend.abi.COPY_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_BYTES
import io.github.charlietap.chasm.compiler.backend.abi.FILL_CHARS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_DOUBLES
import io.github.charlietap.chasm.compiler.backend.abi.FILL_FLOATS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_INTS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_LONGS
import io.github.charlietap.chasm.compiler.backend.abi.FILL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.GUEST_HEAP_EXHAUSTED
import io.github.charlietap.chasm.compiler.backend.abi.I31
import io.github.charlietap.chasm.compiler.backend.abi.I31_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.I31_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.INIT_ARRAY_DATA
import io.github.charlietap.chasm.compiler.backend.abi.INIT_ARRAY_ELEMENTS
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.NULL_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.STORAGE_ARRAY_DATA_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.arraysFill
import io.github.charlietap.chasm.compiler.backend.analysis.form.AggregateForm
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.slot
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ArrayElementKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ArrayStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.FieldStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.LaneKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.arrayElementKind
import io.github.charlietap.chasm.compiler.backend.dex.gc.HALF_BITS
import io.github.charlietap.chasm.compiler.backend.dex.gc.allocateStruct
import io.github.charlietap.chasm.compiler.backend.dex.gc.combineLanes
import io.github.charlietap.chasm.compiler.backend.dex.gc.extendPacked
import io.github.charlietap.chasm.compiler.backend.dex.gc.getLane
import io.github.charlietap.chasm.compiler.backend.dex.gc.maskPacked
import io.github.charlietap.chasm.compiler.backend.dex.gc.putLane
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.runtime.execution.ARRAY_OVERHEAD
import io.github.charlietap.chasm.runtime.execution.I31_BYTES
import io.github.charlietap.chasm.runtime.execution.arrayBytes
import io.github.charlietap.chasm.runtime.execution.maximumArrayLength
import io.github.charlietap.dexter.ArrayKind
import io.github.charlietap.dexter.BinaryOp
import io.github.charlietap.dexter.Cond
import io.github.charlietap.dexter.Conversion
import io.github.charlietap.dexter.LiteralOp

internal fun lowerManagedAggregateInstruction(
    context: LowerContext,
) {
    when (val form = context.facts.plan.aggregates.form(context.position)) {
        is AggregateForm.StructNew -> context.structNew(form.type, form.firstFieldSlot, form.destination)
        is AggregateForm.StructGet -> context.structGet(form.address, form.type, form.field, form.destination, form.signed)
        is AggregateForm.StructSet -> context.structSet(form.address, form.type, form.field, form.value)
        is AggregateForm.RefCastStructGet -> context.refCastStructGet(form.reference, form.typeTest, form.type, form.field, form.destination)
        is AggregateForm.StructGetStructGet -> context.structGetStructGet(form.instruction)
        is AggregateForm.LocalSetStructGet -> {
            context.copyToSlot(form.local, slot(form.source))
            context.structGet(form.source, form.type, form.field, form.destination, signed = null)
        }
        is AggregateForm.ArrayNew -> context.arrayNew(form.type, form.size, form.value, form.destination)
        is AggregateForm.ArrayNewFixed -> context.arrayNewFixed(form.type, form.firstElementSlot, form.size, form.destination)
        is AggregateForm.ArrayGet -> context.arrayGet(form.address, form.type, form.index, form.destination, form.signed)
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

private fun LowerContext.structNew(
    type: TypeIndex,
    firstFieldSlot: Int?,
    destination: Int,
) {

    val storage = worker.storagePlans.struct(type.index)
    chargeAllocation(worker.structSizes.bytes(storage).toLong())
    allocateStruct(storage, type.index)

    if (firstFieldSlot != null) {
        storage.fields.forEachIndexed { index, field -> putFieldValue(Registers.OBJECT, storage, field, slot(firstFieldSlot + index)) }
    }

    storeReference(destination, Registers.OBJECT)
}

private fun LowerContext.structGet(
    addressSlot: Int,
    type: TypeIndex,
    fieldIndex: Int,
    destination: Int,
    signed: Boolean?,
) {

    val storage = worker.storagePlans.struct(type.index)

    loadStructReceiver(addressSlot, storage.className)
    getFieldValue(Registers.OBJECT, storage, storage.fields[fieldIndex], destination, signed)
}

private fun LowerContext.structSet(
    addressSlot: Int,
    type: TypeIndex,
    fieldIndex: Int,
    value: Operand,
) {

    val storage = worker.storagePlans.struct(type.index)

    loadStructReceiver(addressSlot, storage.className)
    putFieldValue(Registers.OBJECT, storage, storage.fields[fieldIndex], value)
}

private fun LowerContext.refCastStructGet(
    referenceSlot: Int,
    typeTest: ReferenceType,
    type: TypeIndex,
    fieldIndex: Int,
    destination: Int,
) {

    loadReference(Registers.OBJECT, referenceSlot)
    val matches = emit.freshLabel()
    branchOnType(Registers.OBJECT, typeTest, matches)
    trap(CAST_FAILED)
    emit.place(matches)

    enterFusedPart(1)
    val storage = worker.storagePlans.struct(type.index)
    receiver(Registers.OBJECT, storage.className)
    getFieldValue(Registers.OBJECT, storage, storage.fields[fieldIndex], destination, signed = null)
}

private fun LowerContext.structGetStructGet(
    instruction: AggregateInstruction.StructGetStructGetS,
) {

    val first = worker.storagePlans.struct(instruction.firstType.index)
    val second = worker.storagePlans.struct(instruction.secondType.index)

    loadStructReceiver(instruction.addressSlot, first.className)
    getLane(Registers.OBJECT, Registers.OBJECT, first, first.fields[instruction.firstFieldIndex].lanes.single())

    enterFusedPart(1)
    receiver(Registers.OBJECT, second.className)
    getFieldValue(Registers.OBJECT, second, second.fields[instruction.secondFieldIndex], instruction.destinationSlot, signed = null)
}

private fun LowerContext.arrayNew(
    type: TypeIndex,
    size: Operand,
    value: Operand?,
    destination: Int,
) {

    val storage = worker.storagePlans.array(type.index)
    val element = arrayElement(type)
    loadInt(Registers.I1, Registers.W0, size)
    chargeArray(storage.elementShift, size, Registers.I1)
    emit.newArray(Registers.SECOND_OBJECT, Registers.I1, element.arrayDescriptor)

    if (value != null && !(value is Operand.Immediate && value.bits == 0L)) {
        fillArray(element.descriptor, value)
    }

    wrapArray(type, storage, element, destination)
}

private fun LowerContext.fillArray(
    element: String,
    value: Operand,
) {

    val fill = arraysFill(fillArrayDescriptor(element), fillValueDescriptor(element))

    when (element) {
        "J" -> {
            loadWide(Registers.W1, value)
            emit.invoke(fill, Registers.SECOND_OBJECT, Registers.W1, Registers.W1 + 1)
        }
        "D" -> {
            loadDouble(Registers.W1, value)
            emit.invoke(fill, Registers.SECOND_OBJECT, Registers.W1, Registers.W1 + 1)
        }
        "F" -> {
            loadFloat(Registers.I0, Registers.W0, value)
            emit.invoke(fill, Registers.SECOND_OBJECT, Registers.I0)
        }
        "I", "B", "C" -> {
            loadInt(Registers.I0, Registers.W0, value)
            narrowStorage(element, Registers.I0)
            emit.invoke(fill, Registers.SECOND_OBJECT, Registers.I0)
        }
        else -> {
            loadReference(Registers.OBJECT, value)
            emit.invoke(fill, Registers.SECOND_OBJECT, Registers.OBJECT)
        }
    }
}

private fun LowerContext.arrayNewFixed(
    type: TypeIndex,
    firstElementSlot: Int,
    size: Int,
    destination: Int,
) {

    val storage = worker.storagePlans.array(type.index)
    val element = arrayElement(type)
    chargeAllocation(arrayBytes(size, storage.elementShift))
    emit.const(Registers.I1, size)
    emit.newArray(Registers.SECOND_OBJECT, Registers.I1, element.arrayDescriptor)

    for (index in 0 until size) {
        emit.const(Registers.I3, index)
        val value = loadElement(element.descriptor, slot(firstElementSlot + index))
        emit.arrayPut(arrayKind(element.descriptor), value, Registers.SECOND_OBJECT, Registers.I3)
    }

    wrapArray(type, storage, element, destination)
}

private fun LowerContext.chargeAllocation(bytes: Long) {

    val limit = worker.gcHeapLimit ?: return

    if (bytes > limit) {
        emit.invoke(GUEST_HEAP_EXHAUSTED)
        return
    }

    emit.constWide(Registers.W1, bytes)
    debitAllocationMeter()
}

private fun LowerContext.chargeArray(
    shift: Int,
    length: Operand,
    lengthRegister: Int,
) {

    val limit = worker.gcHeapLimit
    if (limit != null && length is Operand.Immediate) {
        chargeImmediateArray(shift, length.bits.toInt(), limit)
        return
    }

    val exhausted = trapLabel(GUEST_HEAP_EXHAUSTED)

    emit.branchZero(Cond.Lt, lengthRegister, exhausted)
    emit.const(Registers.W0 + 1, maximumArrayLength(shift, limit))
    emit.branchCompare(Cond.Gt, lengthRegister, Registers.W0 + 1, exhausted)

    if (limit == null) {
        return
    }

    if (shift == 0) {
        emit.literal(LiteralOp.AddInt, Registers.W1, lengthRegister, ARRAY_OVERHEAD)
    } else {
        emit.literal(LiteralOp.ShlInt, Registers.W1, lengthRegister, shift)
        emit.literal(LiteralOp.AddInt, Registers.W1, Registers.W1, ARRAY_OVERHEAD)
    }
    emit.convert(Conversion.IntToLong, Registers.W1, Registers.W1)
    debitAllocationMeter()
}

private fun LowerContext.chargeImmediateArray(
    shift: Int,
    length: Int,
    limit: Long,
) {

    if (length < 0 || length > maximumArrayLength(shift, limit)) {
        emit.invoke(GUEST_HEAP_EXHAUSTED)
        return
    }

    chargeAllocation(arrayBytes(length, shift))
}

private fun LowerContext.debitAllocationMeter() {
    emit.getField(Registers.SECOND_OBJECT, Registers.CONTEXT, CONTEXT_TYPE, ALLOCATION_FIELD, ALLOCATION_METER)
    emit.getField(Registers.W0, Registers.SECOND_OBJECT, ALLOCATION_METER, ALLOCATION_REMAINING_FIELD, ALLOCATION_REMAINING_TYPE)
    emit.binary(BinaryOp.SubLong, Registers.W0, Registers.W0, Registers.W1)
    emit.putField(Registers.W0, Registers.SECOND_OBJECT, ALLOCATION_METER, ALLOCATION_REMAINING_FIELD, ALLOCATION_REMAINING_TYPE)
}

private fun LowerContext.wrapArray(
    type: TypeIndex,
    storage: ArrayStorage,
    element: ArrayElementKind,
    destination: Int,
) {
    loadObject(Registers.THIRD_OBJECT, Resource.Rtt(type.index))
    emit.newInstance(Registers.OBJECT, storage.className)
    emit.invokeConstructor(
        storage.className,
        RTT_TYPE,
        element.arrayDescriptor,
        Registers.OBJECT,
        Registers.THIRD_OBJECT,
        Registers.SECOND_OBJECT,
    )
    storeReference(destination, Registers.OBJECT)
}

private fun LowerContext.arrayElement(type: TypeIndex): ArrayElementKind {
    return arrayElementKind(declarations.arrayElement(type))
}

private fun LowerContext.arrayGet(
    addressSlot: Int,
    type: TypeIndex,
    index: Operand,
    destination: Int,
    signed: Boolean?,
) {

    val element = arrayElement(type).descriptor
    loadArrayData(addressSlot, type, index)

    when (element) {
        "J", "D" -> {
            emit.arrayGet(ArrayKind.Wide, Registers.W0, Registers.SECOND_OBJECT, Registers.I1)
            if (element == "J") store(destination, Registers.W0) else storeDouble(destination, Registers.W0)
        }
        "I", "F", "B", "C" -> {
            emit.arrayGet(arrayKind(element), Registers.I0, Registers.SECOND_OBJECT, Registers.I1)
            widenStorage(element, Registers.I0, signed)
            if (element == "F") storeFloat(destination, Registers.I0) else storeInt(destination, Registers.I0)
        }
        else -> {
            emit.arrayGet(ArrayKind.Object, Registers.OBJECT, Registers.SECOND_OBJECT, Registers.I1)
            storeReference(destination, Registers.OBJECT)
        }
    }
}

private fun LowerContext.arraySet(
    addressSlot: Int,
    type: TypeIndex,
    index: Operand,
    value: Operand,
) {

    val element = arrayElement(type).descriptor
    loadArrayData(addressSlot, type, index)

    emit.arrayPut(arrayKind(element), loadElement(element, value), Registers.SECOND_OBJECT, Registers.I1)
}

private fun LowerContext.loadArrayData(
    addressSlot: Int,
    type: TypeIndex,
    index: Operand,
) {
    loadReference(Registers.OBJECT, addressSlot)
    loadStorageData(type)
    loadInt(Registers.I1, Registers.W0, index)
}

private fun LowerContext.arrayCopy(
    destinationSlot: Int,
    destinationOffset: Operand,
    sourceSlot: Int,
    sourceOffset: Operand,
    count: Operand,
) {
    loadReference(Registers.OBJECT, destinationSlot)
    loadInt(Registers.I0, Registers.W0, destinationOffset)
    loadReference(Registers.SECOND_OBJECT, sourceSlot)
    loadInt(Registers.I1, Registers.W1, sourceOffset)
    loadInt(Registers.I3, Registers.W0, count)
    emit.invoke(COPY_ARRAY, Registers.OBJECT, Registers.I0, Registers.SECOND_OBJECT, Registers.I1, Registers.I3)
}

private fun LowerContext.arrayFill(
    addressSlot: Int,
    type: TypeIndex,
    offset: Operand,
    value: Operand,
    count: Operand,
) {

    val element = arrayElement(type).descriptor
    loadReference(Registers.OBJECT, addressSlot)
    loadInt(Registers.I0, Registers.W0, offset)

    when (element) {
        "J", "D" -> {
            if (element == "J") loadWide(Registers.W1, value) else loadDouble(Registers.W1, value)
            loadInt(Registers.I3, Registers.W0, count)
            emit.invoke(if (element == "J") FILL_LONGS else FILL_DOUBLES, Registers.OBJECT, Registers.I0, Registers.W1, Registers.W1 + 1, Registers.I3)
        }
        "I", "F", "B", "C" -> {
            if (element == "F") loadFloat(Registers.I1, Registers.W1, value) else loadInt(Registers.I1, Registers.W1, value)
            loadInt(Registers.I3, Registers.W0, count)
            val fill = when (element) {
                "I" -> FILL_INTS
                "F" -> FILL_FLOATS
                "B" -> FILL_BYTES
                else -> FILL_CHARS
            }
            emit.invoke(fill, Registers.OBJECT, Registers.I0, Registers.I1, Registers.I3)
        }
        else -> {
            loadReference(Registers.SECOND_OBJECT, value)
            loadInt(Registers.I3, Registers.W0, count)
            emit.invoke(FILL_OBJECTS, Registers.OBJECT, Registers.I0, Registers.SECOND_OBJECT, Registers.I3)
        }
    }
}

private fun LowerContext.arrayNewData(
    type: TypeIndex,
    data: Int,
    width: Int,
    offset: Operand,
    length: Operand,
    destination: Int,
) {

    val storage = worker.storagePlans.array(type.index)
    val element = arrayElement(type)
    loadObject(Registers.OBJECT, Resource.Data(data))
    loadInt(Registers.I0, Registers.W0, offset)
    loadInt(Registers.I1, Registers.W1, length)
    emit.const(Registers.I3, width)
    emit.invoke(CHECK_DATA_RANGE, Registers.OBJECT, Registers.I0, Registers.I1, Registers.I3)
    chargeArray(storage.elementShift, length, Registers.I1)
    emit.newArray(Registers.SECOND_OBJECT, Registers.I1, element.arrayDescriptor)
    emit.const(Registers.I3, 0)
    emit.invoke(COPY_DATA, Registers.OBJECT, Registers.I0, Registers.SECOND_OBJECT, Registers.I3, Registers.I1)

    wrapArray(type, storage, element, destination)
}

private fun LowerContext.arrayNewElement(
    type: TypeIndex,
    element: Int,
    offset: Operand,
    length: Operand,
    destination: Int,
) {

    val storage = worker.storagePlans.array(type.index)
    val kind = arrayElement(type)
    loadObject(Registers.OBJECT, Resource.ReferenceSegment(element))
    loadInt(Registers.I0, Registers.W0, offset)
    loadInt(Registers.I1, Registers.W1, length)
    emit.invoke(CHECK_ELEMENT_RANGE, Registers.OBJECT, Registers.I0, Registers.I1)
    chargeArray(storage.elementShift, length, Registers.I1)
    emit.newArray(Registers.SECOND_OBJECT, Registers.I1, kind.arrayDescriptor)
    emit.const(Registers.I3, 0)
    emit.invoke(COPY_ELEMENTS, Registers.OBJECT, Registers.I0, Registers.SECOND_OBJECT, Registers.I3, Registers.I1)

    wrapArray(type, storage, kind, destination)
}

private fun LowerContext.arrayInitData(
    addressSlot: Int,
    destinationOffset: Operand,
    data: Int,
    sourceOffset: Operand,
    count: Operand,
    width: Int,
) {

    loadObject(Registers.SECOND_OBJECT, Resource.Data(data))
    loadReference(Registers.OBJECT, addressSlot)
    loadInt(Registers.I0, Registers.W0, destinationOffset)
    loadInt(Registers.I1, Registers.W1, sourceOffset)
    loadInt(Registers.I3, Registers.W0, count)

    val window = registers.window
    emit.moveObject(window, Registers.OBJECT)
    emit.move(window + 1, Registers.I0)
    emit.moveObject(window + 2, Registers.SECOND_OBJECT)
    emit.move(window + 3, Registers.I1)
    emit.move(window + 4, Registers.I3)
    emit.const(Registers.I0, width)
    emit.move(window + 5, Registers.I0)
    emit.invokeRange(INIT_ARRAY_DATA, window, INIT_ARRAY_DATA.words)
    restoreWindow(binding = true)
}

private fun LowerContext.arrayInitElement(
    addressSlot: Int,
    destinationOffset: Operand,
    element: Int,
    sourceOffset: Operand,
    count: Operand,
) {

    loadObject(Registers.SECOND_OBJECT, Resource.ReferenceSegment(element))
    loadReference(Registers.OBJECT, addressSlot)
    loadInt(Registers.I0, Registers.W0, destinationOffset)
    loadInt(Registers.I1, Registers.W1, sourceOffset)
    loadInt(Registers.I3, Registers.W0, count)
    emit.invoke(INIT_ARRAY_ELEMENTS, Registers.OBJECT, Registers.I0, Registers.SECOND_OBJECT, Registers.I1, Registers.I3)
}

private fun LowerContext.arrayLen(
    addressSlot: Int,
    element: ArrayElement?,
    destination: Int,
) {

    loadReference(Registers.OBJECT, addressSlot)
    if (element == null) {
        checkedReceiver(Registers.OBJECT, MANAGED_ARRAY)
        emit.invoke(ARRAY_LENGTH, Registers.OBJECT)
        emit.moveResult(Registers.I0)
        return storeInt(destination, Registers.I0)
    }

    val kind = arrayElementKind(element)
    val className = worker.storagePlans.array(kind).className

    receiver(Registers.OBJECT, className)
    emit.getField(Registers.SECOND_OBJECT, Registers.OBJECT, className, STORAGE_ARRAY_DATA_FIELD, kind.arrayDescriptor)
    emit.arrayLength(Registers.I0, Registers.SECOND_OBJECT)
    storeInt(destination, Registers.I0)
}

private fun LowerContext.loadStorageData(type: TypeIndex) {

    val className = worker.storagePlans.array(type.index).className

    receiver(Registers.OBJECT, className)
    emit.getField(Registers.SECOND_OBJECT, Registers.OBJECT, className, STORAGE_ARRAY_DATA_FIELD, arrayElement(type).arrayDescriptor)
}

private fun LowerContext.refI31(
    value: Operand,
    destination: Int,
) {

    loadInt(Registers.I0, Registers.W0, value)

    if (worker.gcHeapLimit == null) {
        emit.invoke(I31, Registers.I0)
        emit.moveResultObject(Registers.OBJECT)
    } else {
        chargeAllocation(I31_BYTES)
        emit.newInstance(Registers.OBJECT, I31_REFERENCE)
        emit.invokeConstructor(I31_REFERENCE, "I", Registers.OBJECT, Registers.I0)
    }

    storeReference(destination, Registers.OBJECT)
}

private fun LowerContext.i31Get(
    valueSlot: Int,
    destination: Int,
    signed: Boolean,
) {

    loadReference(Registers.OBJECT, valueSlot)
    receiver(Registers.OBJECT, I31_REFERENCE)
    emit.getField(Registers.I0, Registers.OBJECT, I31_VALUE)

    if (signed) {
        emit.literal(LiteralOp.ShlInt, Registers.I0, Registers.I0, 1)
        emit.literal(LiteralOp.ShrInt, Registers.I0, Registers.I0, 1)
    }

    storeInt(destination, Registers.I0)
}

private fun LowerContext.receiver(
    register: Int,
    owner: String,
) {
    emit.checkCast(register, owner)
}

private fun LowerContext.loadStructReceiver(
    slot: Int,
    owner: String,
) {

    val home = registers.home(slot, kinds.readKind(slot, SlotKindFlow.OBJECT), position)
    val inPlace = chunk == null && home < CHECK_CAST_REGISTERS
    when {
        inPlace && facts.plan.aggregates.receiverTypeEstablished(position) -> emit.moveObject(Registers.OBJECT, home)
        inPlace -> {
            emit.checkCast(home, owner)
            emit.moveObject(Registers.OBJECT, home)
        }
        else -> {
            emit.moveObject(Registers.OBJECT, home)
            emit.checkCast(Registers.OBJECT, owner)
        }
    }
}

private fun LowerContext.checkedReceiver(
    register: Int,
    owner: String,
) {
    emit.branchZero(Cond.Eq, register, trapLabel(NULL_REFERENCE))
    emit.checkCast(register, owner)
}

private fun LowerContext.getFieldValue(
    receiverRegister: Int,
    storage: StructStorage,
    field: FieldStorage,
    destination: Int,
    signed: Boolean?,
) {

    val lanes = field.lanes
    if (lanes.size == 2) {
        getLane(Registers.I0, receiverRegister, storage, lanes[0])
        getLane(Registers.I1, receiverRegister, storage, lanes[1])
        combineLanes(Registers.W0, Registers.I0, Registers.I1)
        store(destination, Registers.W0)
        return
    }

    val lane = lanes.single()
    if (lane.kind == LaneKind.REFERENCE) {
        getLane(Registers.SECOND_OBJECT, receiverRegister, storage, lane)
        storeReference(destination, Registers.SECOND_OBJECT)
        return
    }

    getLane(Registers.I0, receiverRegister, storage, lane)
    extendPacked(field.type, Registers.I0, signed)
    storeInt(destination, Registers.I0)
}

private fun LowerContext.putFieldValue(
    receiverRegister: Int,
    storage: StructStorage,
    field: FieldStorage,
    value: Operand,
) {

    val lanes = field.lanes
    if (lanes.size == 2) {
        loadWide(Registers.W1, value)
        emit.convert(Conversion.LongToInt, Registers.I0, Registers.W1)
        putLane(Registers.I0, receiverRegister, storage, lanes[0])
        emit.const(Registers.NARROW, HALF_BITS)
        emit.binary(BinaryOp.UshrLong, Registers.W1, Registers.W1, Registers.NARROW)
        emit.convert(Conversion.LongToInt, Registers.I0, Registers.W1)
        putLane(Registers.I0, receiverRegister, storage, lanes[1])
        return
    }

    val lane = lanes.single()
    if (lane.kind == LaneKind.REFERENCE) {
        loadReference(Registers.SECOND_OBJECT, value)
        putLane(Registers.SECOND_OBJECT, receiverRegister, storage, lane)
        return
    }

    loadInt(Registers.I0, Registers.W0, value)
    maskPacked(field.type, Registers.I0)
    putLane(Registers.I0, receiverRegister, storage, lane)
}

private fun LowerContext.loadElement(
    element: String,
    value: Operand,
): Int {

    if (element.length == 1) {
        return loadStorage(element, value, Registers.OBJECT)
    }

    loadReference(Registers.OBJECT, value)
    return Registers.OBJECT
}

private fun LowerContext.loadStorage(
    descriptor: String,
    value: Operand,
    referenceRegister: Int,
): Int {
    return when (descriptor) {
        "J" -> {
            loadWide(Registers.W1, value)
            Registers.W1
        }
        "D" -> {
            loadDouble(Registers.W1, value)
            Registers.W1
        }
        "F" -> {
            loadFloat(Registers.I0, Registers.W0, value)
            Registers.I0
        }
        "I", "B", "C" -> {
            loadInt(Registers.I0, Registers.W0, value)
            narrowStorage(descriptor, Registers.I0)
            Registers.I0
        }
        else -> {
            loadReference(referenceRegister, value)
            emit.checkCast(referenceRegister, descriptor)
            referenceRegister
        }
    }
}

private fun LowerContext.narrowStorage(
    descriptor: String,
    register: Int,
) {
    when (descriptor) {
        "B" -> emit.convert(Conversion.IntToByte, register, register)
        "C" -> emit.convert(Conversion.IntToChar, register, register)
    }
}

private fun LowerContext.widenStorage(
    descriptor: String,
    register: Int,
    signed: Boolean?,
) {
    when {
        descriptor == "B" && signed == false -> emit.literal(LiteralOp.AndInt, register, register, 0xFF)
        descriptor == "C" && signed == true -> emit.convert(Conversion.IntToShort, register, register)
    }
}

private fun arrayKind(element: String): ArrayKind {
    return when (element) {
        "I", "F" -> ArrayKind.Int
        "J", "D" -> ArrayKind.Wide
        "B" -> ArrayKind.Byte
        "C" -> ArrayKind.Char
        else -> ArrayKind.Object
    }
}

private fun fillArrayDescriptor(element: String): String {
    return if (element.length == 1) "[$element" else "[$OBJECT_TYPE"
}

private fun fillValueDescriptor(element: String): String {
    return if (element.length == 1) element else OBJECT_TYPE
}

private const val CHECK_CAST_REGISTERS = 256
