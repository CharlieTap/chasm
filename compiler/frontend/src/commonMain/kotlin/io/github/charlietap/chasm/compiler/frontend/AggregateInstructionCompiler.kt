package io.github.charlietap.chasm.compiler.frontend

import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.cir.PackedType
import io.github.charlietap.chasm.compiler.frontend.context.FunctionCompilationContext
import io.github.charlietap.chasm.compiler.frontend.context.arrayElement
import io.github.charlietap.chasm.compiler.frontend.context.data
import io.github.charlietap.chasm.compiler.frontend.context.element
import io.github.charlietap.chasm.compiler.frontend.context.structField
import io.github.charlietap.chasm.compiler.frontend.context.type
import io.github.charlietap.chasm.compiler.frontend.context.typeId
import io.github.charlietap.chasm.compiler.frontend.instruction.emitAnyConvertExtern
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayCopy
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayFill
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayInitData
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayInitElement
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayLen
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayNew
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayNewData
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayNewDefault
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayNewElement
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArrayNewFixed
import io.github.charlietap.chasm.compiler.frontend.instruction.emitArraySet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitExternConvertAny
import io.github.charlietap.chasm.compiler.frontend.instruction.emitI31Get
import io.github.charlietap.chasm.compiler.frontend.instruction.emitLocalSetStructGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefCastStructGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefI31
import io.github.charlietap.chasm.compiler.frontend.instruction.emitStructGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitStructGetStructGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitStructNew
import io.github.charlietap.chasm.compiler.frontend.instruction.emitStructNewDefault
import io.github.charlietap.chasm.compiler.frontend.instruction.emitStructSet
import io.github.charlietap.chasm.compiler.frontend.operand.Operand
import io.github.charlietap.chasm.compiler.frontend.operand.OperandSourceKind
import io.github.charlietap.chasm.compiler.frontend.operand.isImmediate
import io.github.charlietap.chasm.compiler.frontend.operand.sourceSlot
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types

internal fun compileAggregateAccessChain(
    state: FunctionCompilationContext,
    first: Any?,
    second: AggregateInstruction.StructGet,
): Boolean = when (first) {
    is ReferenceInstruction.RefCast -> {
        state.instructions.consume()
        compileRefCastStructGet(state = state, cast = first, get = second)
        true
    }
    is AggregateInstruction.StructGet -> {
        val field = state.compiler.structField(first.typeIndex, first.fieldIndex)
        if (field.isReference) {
            state.instructions.consume()
            compileStructGetStructGet(state = state, first = first, second = second)
            true
        } else {
            false
        }
    }
    is VariableInstruction.LocalTee -> compileLocalTeeStructGet(state = state, tee = first, get = second)
    else -> false
}

private fun compileRefCastStructGet(
    state: FunctionCompilationContext,
    cast: ReferenceInstruction.RefCast,
    get: AggregateInstruction.StructGet,
) {
    val reference = state.pop()
    val resultType = state.compiler.structField(get.typeIndex, get.fieldIndex).unpacked
    val destination = destination(state, reference)
    state.emitRefCastStructGet(
        referenceSlot = reference.let { source ->
            if (source.isImmediate) state.materialize(reference) else source.sourceSlot
        },
        destinationSlot = destination.slot,
        typeTest = cast.referenceType,
        type = state.compiler.type(get.typeIndex),
        fieldIndex = get.fieldIndex.toInt(),
    )
    completeDestination(state, resultType, destination)
}

private fun compileStructGetStructGet(
    state: FunctionCompilationContext,
    first: AggregateInstruction.StructGet,
    second: AggregateInstruction.StructGet,
) {
    val address = state.pop()
    val resultType = state.compiler.structField(second.typeIndex, second.fieldIndex).unpacked
    val destination = destination(state, address)
    state.emitStructGetStructGet(
        addressSlot = address.let { source ->
            if (source.isImmediate) state.materialize(address) else source.sourceSlot
        },
        destinationSlot = destination.slot,
        firstType = state.compiler.type(first.typeIndex),
        firstFieldIndex = first.fieldIndex.toInt(),
        secondType = state.compiler.type(second.typeIndex),
        secondFieldIndex = second.fieldIndex.toInt(),
    )
    completeDestination(state, resultType, destination)
}

private fun compileLocalTeeStructGet(
    state: FunctionCompilationContext,
    tee: VariableInstruction.LocalTee,
    get: AggregateInstruction.StructGet,
): Boolean {
    val reference = state.operands.lastOrNull() ?: return false
    val sourceSlot = when (reference.sourceKind) {
        OperandSourceKind.Local,
        OperandSourceKind.Frame,
        -> reference.sourceSlot
        else -> return false
    }
    val localIndex = tee.localIdx.toInt()
    val localSlot = state.layout.localSlot(localIndex)
    if (sourceSlot == localSlot) return false

    state.instructions.consume()
    state.pop()
    state.preserveLocal(localIndex)
    val resultType = state.compiler.structField(get.typeIndex, get.fieldIndex).unpacked
    val destination = destination(state, reference)
    state.emitLocalSetStructGet(
        sourceSlot = sourceSlot,
        localSlot = localSlot,
        destinationSlot = destination.slot,
        type = state.compiler.type(get.typeIndex),
        fieldIndex = get.fieldIndex.toInt(),
    )
    completeDestination(state, resultType, destination)
    return true
}

internal fun compileAggregateInstruction(
    state: FunctionCompilationContext,
    instruction: AggregateInstruction,
): Unit = when (instruction) {
    is AggregateInstruction.StructNew -> {
        val fields = state.pop(state.compiler.types.fieldCount(state.compiler.typeId(instruction.typeIndex)))
        val destination = destination(state, fields.firstOrNull())
        val contiguousSource = state.contiguousFrameSourceOrNull(fields)
        val materializedFields = fields.isNotEmpty() && contiguousSource == null
        val firstFieldSlot = contiguousSource ?: if (fields.isEmpty()) {
            destination.slot
        } else {
            state.materializeContiguous(fields)
        }
        state.emitStructNew(
            firstFieldSlot = firstFieldSlot,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
        )
        if (materializedFields) state.releaseContiguous(firstFieldSlot, fields.size)
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.StructNewDefault -> {
        val destination = destination(state, null)
        state.emitStructNewDefault(
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
        )
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.StructGet,
    is AggregateInstruction.StructGetSigned,
    is AggregateInstruction.StructGetUnsigned,
    -> {
        val address = state.pop()
        val typeIndex = when (instruction) {
            is AggregateInstruction.StructGet -> instruction.typeIndex
            is AggregateInstruction.StructGetSigned -> instruction.typeIndex
            is AggregateInstruction.StructGetUnsigned -> instruction.typeIndex
        }
        val fieldIndex = when (instruction) {
            is AggregateInstruction.StructGet -> instruction.fieldIndex
            is AggregateInstruction.StructGetSigned -> instruction.fieldIndex
            is AggregateInstruction.StructGetUnsigned -> instruction.fieldIndex
        }
        val fieldType = state.compiler.structField(typeIndex, fieldIndex)
        val resultType = fieldType.unpacked
        val destination = destination(state, address)
        state.emitStructGet(
            signed = when (instruction) {
                is AggregateInstruction.StructGet -> null
                is AggregateInstruction.StructGetSigned -> true
                is AggregateInstruction.StructGetUnsigned -> false
            },
            packedType = packedType(fieldType),
            addressSlot = state.operandSlot(address),
            destinationSlot = destination.slot,
            type = state.compiler.type(typeIndex),
            fieldIndex = fieldIndex.toInt(),
        )
        completeDestination(state, resultType, destination)
    }
    is AggregateInstruction.StructSet -> {
        val value = state.pop()
        val address = state.pop()
        state.emitStructSet(
            value = value,
            addressSlot = state.operandSlot(address),
            fieldIndex = instruction.fieldIndex.toInt(),
            type = state.compiler.type(instruction.typeIndex),
        )
    }
    is AggregateInstruction.ArrayNew -> {
        val size = state.pop()
        val value = state.pop()
        val destination = destination(state, value)
        state.emitArrayNew(
            size = size,
            value = value,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
        )
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.ArrayNewFixed -> {
        val length = instruction.size.toInt()
        val values = state.pop(length)
        val destination = destination(state, values.firstOrNull())
        val contiguousSource = state.contiguousFrameSourceOrNull(values)
        val materializedValues = values.isNotEmpty() && contiguousSource == null
        val firstElementSlot = contiguousSource ?: if (values.isEmpty()) {
            destination.slot
        } else {
            state.materializeContiguous(values)
        }
        state.emitArrayNewFixed(
            firstElementSlot = firstElementSlot,
            length = length,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
        )
        if (materializedValues) state.releaseContiguous(firstElementSlot, length)
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.ArrayNewDefault -> {
        val size = state.pop()
        val destination = destination(state, size)
        state.emitArrayNewDefault(
            size = size,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
        )
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.ArrayNewData -> {
        val length = state.pop()
        val sourceOffset = state.pop()
        val destination = destination(state, sourceOffset)
        val fieldWidthInBytes = byteWidth(state.compiler.arrayElement(instruction.typeIndex))
        state.emitArrayNewData(
            sourceOffset = sourceOffset,
            length = length,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
            data = state.compiler.data(instruction.dataIndex),
            fieldWidthInBytes = fieldWidthInBytes,
        )
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.ArrayNewElement -> {
        val length = state.pop()
        val sourceOffset = state.pop()
        val destination = destination(state, sourceOffset)
        state.emitArrayNewElement(
            sourceOffset = sourceOffset,
            length = length,
            destinationSlot = destination.slot,
            type = state.compiler.type(instruction.typeIndex),
            element = state.compiler.element(instruction.elementIndex),
        )
        completeReferenceDestination(state, instruction.typeIndex, destination)
    }
    is AggregateInstruction.ArrayGet,
    is AggregateInstruction.ArrayGetSigned,
    is AggregateInstruction.ArrayGetUnsigned,
    -> {
        val field = state.pop()
        val address = state.pop()
        val typeIndex = when (instruction) {
            is AggregateInstruction.ArrayGet -> instruction.typeIndex
            is AggregateInstruction.ArrayGetSigned -> instruction.typeIndex
            is AggregateInstruction.ArrayGetUnsigned -> instruction.typeIndex
        }
        val destination = destination(state, address)
        val fieldType = state.compiler.arrayElement(typeIndex)
        state.emitArrayGet(
            signed = when (instruction) {
                is AggregateInstruction.ArrayGet -> null
                is AggregateInstruction.ArrayGetSigned -> true
                is AggregateInstruction.ArrayGetUnsigned -> false
            },
            packedType = packedType(fieldType),
            addressSlot = state.operandSlot(address),
            field = field,
            destinationSlot = destination.slot,
            type = state.compiler.type(typeIndex),
        )
        completeDestination(state, fieldType.unpacked, destination)
    }
    is AggregateInstruction.ArraySet -> {
        val value = state.pop()
        val field = state.pop()
        val address = state.pop()
        state.emitArraySet(value, field, state.operandSlot(address), state.compiler.type(instruction.typeIndex))
    }
    is AggregateInstruction.ArrayLen -> {
        val address = state.pop()
        val destination = destination(state, address)
        state.emitArrayLen(state.operandSlot(address), destination.slot, concreteArrayElement(address.type, state.compiler.types))
        completeDestination(state, TypeWord.I32, destination)
    }
    is AggregateInstruction.ArrayFill -> {
        val elements = state.pop()
        val value = state.pop()
        val offset = state.pop()
        val address = state.pop()
        state.emitArrayFill(elements, value, offset, state.operandSlot(address), state.compiler.type(instruction.typeIndex))
    }
    is AggregateInstruction.ArrayCopy -> {
        val elements = state.pop()
        val sourceOffset = state.pop()
        val sourceAddress = state.pop()
        val destinationOffset = state.pop()
        val destinationAddress = state.pop()
        state.emitArrayCopy(
            elements,
            sourceOffset,
            destinationOffset,
            state.operandSlot(sourceAddress),
            state.operandSlot(destinationAddress),
        )
    }
    is AggregateInstruction.ArrayInitData -> {
        val elements = state.pop()
        val sourceOffset = state.pop()
        val destinationOffset = state.pop()
        val address = state.pop()
        val elementByteWidth = byteWidth(state.compiler.arrayElement(instruction.typeIndex))
        state.emitArrayInitData(
            elements,
            sourceOffset,
            destinationOffset,
            state.operandSlot(address),
            state.compiler.data(instruction.dataIndex),
            elementByteWidth,
        )
    }
    is AggregateInstruction.ArrayInitElement -> {
        val elements = state.pop()
        val sourceOffset = state.pop()
        val destinationOffset = state.pop()
        val address = state.pop()
        state.emitArrayInitElement(
            elements,
            sourceOffset,
            destinationOffset,
            state.operandSlot(address),
            state.compiler.element(instruction.elementIndex),
        )
    }
    is AggregateInstruction.RefI31 -> {
        val value = state.pop()
        val destination = destination(state, value)
        state.emitRefI31(value, destination.slot)
        completeDestination(state, I31_REFERENCE_TYPE, destination)
    }
    is AggregateInstruction.I31GetSigned,
    is AggregateInstruction.I31GetUnsigned,
    -> {
        val value = state.pop()
        val destination = destination(state, value)
        state.emitI31Get(instruction is AggregateInstruction.I31GetSigned, state.operandSlot(value), destination.slot)
        completeDestination(state, TypeWord.I32, destination)
    }
    is AggregateInstruction.AnyConvertExtern,
    is AggregateInstruction.ExternConvertAny,
    -> {
        val value = state.pop()
        val destination = destination(state, value)
        val outputHeapType = if (instruction is AggregateInstruction.AnyConvertExtern) TypeCode.ANY else TypeCode.EXTERN
        if (instruction is AggregateInstruction.AnyConvertExtern) {
            state.emitAnyConvertExtern(state.operandSlot(value), destination.slot)
        } else {
            state.emitExternConvertAny(state.operandSlot(value), destination.slot)
        }
        completeDestination(state, TypeWord.abstract(outputHeapType, value.type.isNullable), destination)
    }
}

private fun FunctionCompilationContext.operandSlot(operand: Operand): Int =
    if (operand.isImmediate) materialize(operand) else operand.sourceSlot

private fun completeReferenceDestination(
    state: FunctionCompilationContext,
    typeIndex: Index.TypeIndex,
    destination: Destination,
) {
    completeDestination(state, TypeWord.concrete(state.compiler.typeId(typeIndex), nullable = false), destination)
}

private val I31_REFERENCE_TYPE = TypeWord.abstract(TypeCode.I31, nullable = false)

private fun packedType(field: TypeWord): PackedType? {
    return when (field.storage.bits) {
        TypeCode.I8 -> PackedType.I8
        TypeCode.I16 -> PackedType.I16
        else -> null
    }
}

private fun byteWidth(element: TypeWord): Int {
    return when (element.storage.bits) {
        TypeCode.I8 -> Byte.SIZE_BYTES
        TypeCode.I16 -> Short.SIZE_BYTES
        TypeCode.I32, TypeCode.F32 -> Int.SIZE_BYTES
        TypeCode.I64, TypeCode.F64 -> Long.SIZE_BYTES
        TypeCode.V128 -> 2 * Long.SIZE_BYTES
        else -> error("a reference has no width in bytes")
    }
}

private fun concreteArrayElement(
    type: TypeWord,
    types: Types,
): ArrayElement? {

    if (!type.isConcrete || types.compositeKind(type.id) != CompositeKind.Array) {
        return null
    }

    val element = types.field(type.id, 0).storage

    return when {
        element.isReference -> ArrayElement.REFERENCE
        element.bits == TypeCode.I8 -> ArrayElement.I8
        element.bits == TypeCode.I16 -> ArrayElement.I16
        element.bits == TypeCode.I32 -> ArrayElement.I32
        element.bits == TypeCode.I64 -> ArrayElement.I64
        element.bits == TypeCode.F32 -> ArrayElement.F32
        element.bits == TypeCode.F64 -> ArrayElement.F64
        else -> null
    }
}
