package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.compiled.format.MEMORY_ACCESS_READ
import io.github.charlietap.chasm.compiled.format.MEMORY_ACCESS_WRITE
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_LOAD
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_LOAD_16_S
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_LOAD_8_S
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_STORE
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_STORE_16
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_STORE_8
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I64_LOAD
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I64_STORE
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_GET_BYTE
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_GET_INT
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_GET_LONG
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_GET_SHORT
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_PUT_BYTE
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_PUT_INT
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_PUT_LONG
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_PUT_SHORT
import io.github.charlietap.chasm.compiler.backend.abi.BYTE_BUFFER_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_ACCESS_OUT_OF_BOUNDS
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_BYTE_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_BYTE_BUFFER
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_COPY
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_FILL
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_OUT_OF_BOUNDS
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_SIZE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_GET_BYTE
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_GET_INT
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_GET_LONG
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_PUT_BYTE
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_PUT_INT
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_PUT_LONG
import io.github.charlietap.chasm.compiler.backend.abi.memoryAccess
import io.github.charlietap.chasm.compiler.backend.analysis.form.BulkMemory
import io.github.charlietap.chasm.compiler.backend.analysis.form.MemoryAccess
import io.github.charlietap.chasm.compiler.backend.analysis.form.MemoryOperation
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.function.BoundsCheck
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

internal fun lowerMemoryInstruction(
    instruction: MemoryInstruction,
    context: LowerContext,
) {
    val access = context.forms.access(context.position)
    if (access != null) {
        return if (context.locals.memoryMode != MemoryMode.Helper && access.memory.index == 0) context.inlineAccess(access) else context.memoryAccess(access)
    }
    when (val bulk = context.forms.bulk(context.position)) {
        is BulkMemory.Copy -> return context.memoryCopy(bulk)
        is BulkMemory.Fill -> return context.memoryFill(bulk)
        null -> Unit
    }
    val call = context.forms.helperCall(context.position) ?: unsupported(instruction)
    context.lowerHelperCall(call)
}

internal fun LowerContext.refreshMemory() {
    if (locals.memoryMode == MemoryMode.Helper) return
    pushResource(Resource.Memory(0))
    emit.insn(Instruction.Dup)
    if (locals.memoryMode == MemoryMode.ByteBuffer) {
        emit.getField(MEMORY_BYTE_BUFFER)
        emit.checkCast(BYTE_BUFFER_TYPE)
        emit.store(LocalKind.Reference, locals.memoryBuffer)
    } else {
        emit.getField(MEMORY_BYTE_ARRAY)
        emit.store(LocalKind.Reference, locals.memoryBytes)
    }
    emit.getField(MEMORY_SIZE)
    emit.store(LocalKind.Int, locals.memorySize)
}

internal fun LowerContext.initializeMemory() {
    if (locals.memoryMode == MemoryMode.Unsafe) {
        pushResource(Resource.Unsafe)
        emit.store(LocalKind.Reference, locals.unsafe)
        pushResource(Resource.ByteArrayBase)
        emit.store(LocalKind.Long, locals.byteArrayBase)
    }
    refreshMemory()
}

private fun LowerContext.memoryAccess(
    access: MemoryAccess,
) {
    val operation = access.operation
    val type = operation.type
    pushResource(Resource.Memory(access.memory.index))
    pushInt(access.address)
    emit.int(access.offset)
    val value = access.value
    if (value == null) {
        emit.invokeStatic(memoryAccess(operation.helperName, value = null, result = descriptor(type)))
        store(type, access.destination)
    } else {
        push(type, value)
        emit.invokeStatic(memoryAccess(operation.helperName, value = descriptor(type), result = null))
    }
}

private fun LowerContext.inlineAccess(
    access: MemoryAccess,
) {

    val memoryMode = locals.memoryMode
    val helperChecksBounds = memoryMode == MemoryMode.ByteBuffer && !module.options.stacktraces
    val width = access.operation.width
    val offset = access.offset.toLong() and 0xFFFF_FFFFL
    val reach = offset + width
    val address = access.address
    if (reach > Int.MAX_VALUE) {
        accessOutOfBounds(access) { pushUnsignedAddress(address, offset) }
        return
    }

    if (address is Operand.Immediate) {
        val effective = (address.bits and 0xFFFF_FFFFL) + offset
        if (effective + width > Int.MAX_VALUE) {
            accessOutOfBounds(access) { emit.long(effective) }
            return
        }
        if (facts.plan.accesses.check(position) == BoundsCheck.Checked) {
            val outOfBounds = outOfBounds(access) { emit.long(effective) }
            emit.int(effective.toInt())
            emit.load(LocalKind.Int, locals.memorySize)
            emit.int(width)
            emit.insn(Instruction.SubInt)
            emit.branch(Condition.IntGreater, outOfBounds)
        }
        emit.int(effective.toInt())
        emit.store(LocalKind.Int, locals.scratchInt)
    } else if (facts.plan.accesses.check(position) == BoundsCheck.Proven) {
        pushInt(address)
        if (access.offset != 0) {
            emit.int(access.offset)
            emit.insn(Instruction.AddInt)
        }
        emit.store(LocalKind.Int, locals.scratchInt)
    } else if (helperChecksBounds) {
        helperBufferAccess(access)
        return
    } else {
        val outOfBounds = outOfBounds(access) { pushUnsignedScratch(offset) }
        pushInt(address)
        emit.insn(Instruction.Dup)
        emit.store(LocalKind.Int, locals.scratchInt)
        emit.branch(Condition.Negative, outOfBounds)
        emit.load(LocalKind.Int, locals.scratchInt)
        emit.load(LocalKind.Int, locals.memorySize)
        emit.int(reach.toInt())
        emit.insn(Instruction.SubInt)
        emit.branch(Condition.IntGreater, outOfBounds)
        if (access.offset != 0) {
            emit.load(LocalKind.Int, locals.scratchInt)
            emit.int(access.offset)
            emit.insn(Instruction.AddInt)
            emit.store(LocalKind.Int, locals.scratchInt)
        }
    }

    val value = access.value
    when {
        value == null -> inlineLoad(access.operation, access.destination)
        memoryMode == MemoryMode.ByteBuffer -> bufferStore(access.operation, value)
        else -> inlineStore(access.operation, value)
    }
}

private fun LowerContext.helperBufferAccess(access: MemoryAccess) {

    val operation = access.operation
    emit.load(LocalKind.Reference, locals.memoryBuffer)
    emit.load(LocalKind.Int, locals.memorySize)
    pushInt(access.address)
    emit.int(access.offset)

    val value = access.value
    if (value == null) {
        when (operation.width) {
            1 -> emit.invokeStatic(BUFFER_I32_LOAD_8_S)
            2 -> {
                emit.invokeStatic(BUFFER_I32_LOAD_16_S)
                if (!operation.signed) {
                    mask(0xFFFF)
                }
            }
            4 -> emit.invokeStatic(BUFFER_I32_LOAD)
            else -> emit.invokeStatic(BUFFER_I64_LOAD)
        }
        widenLoadedValue(operation)
        store(operation.type, access.destination)
        return
    }

    pushValueToStore(operation, value)
    emit.invokeStatic(
        when (operation.width) {
            1 -> BUFFER_I32_STORE_8
            2 -> BUFFER_I32_STORE_16
            4 -> BUFFER_I32_STORE
            else -> BUFFER_I64_STORE
        },
    )
}

private fun LowerContext.inlineLoad(
    operation: MemoryOperation,
    destination: Int,
) {

    if (locals.memoryMode == MemoryMode.ByteBuffer) {
        bufferLoad(operation)
    } else {
        when (operation.width) {
            1 -> loadByte(0)
            2 -> loadShort(operation.signed)
            4 -> loadInt()
            else -> loadLong()
        }
    }

    widenLoadedValue(operation)
    store(operation.type, destination)
}

private fun LowerContext.bufferLoad(operation: MemoryOperation) {

    emit.load(LocalKind.Reference, locals.memoryBuffer)
    emit.load(LocalKind.Int, locals.scratchInt)

    when (operation.width) {
        1 -> emit.invokeVirtual(BYTE_BUFFER_GET_BYTE)
        2 -> {
            emit.invokeVirtual(BYTE_BUFFER_GET_SHORT)
            if (!operation.signed) {
                mask(0xFFFF)
            }
        }
        4 -> emit.invokeVirtual(BYTE_BUFFER_GET_INT)
        else -> emit.invokeVirtual(BYTE_BUFFER_GET_LONG)
    }
}

private fun LowerContext.widenLoadedValue(operation: MemoryOperation) {

    val wide = operation.type == NumberType.I64 || operation.type == NumberType.F64

    when (operation.width) {
        1 -> {
            if (!operation.signed) {
                mask(0xFF)
            }
            if (wide) {
                emit.insn(Instruction.IntToLong)
            }
        }
        2 -> {
            if (wide) {
                emit.insn(Instruction.IntToLong)
            }
        }
        4 -> {
            when {
                operation.type == NumberType.F32 -> emit.invokeStatic(INT_BITS_TO_FLOAT)
                operation.signed -> emit.insn(Instruction.IntToLong)
                wide -> {
                    emit.insn(Instruction.IntToLong)
                    emit.long(0xFFFF_FFFFL)
                    emit.insn(Instruction.AndLong)
                }
            }
        }
        else -> {
            if (operation.type == NumberType.F64) {
                emit.invokeStatic(LONG_BITS_TO_DOUBLE)
            }
        }
    }
}

private fun LowerContext.pushValueToStore(
    operation: MemoryOperation,
    value: Operand,
) {
    val type = operation.type
    when (operation.width) {
        1, 2, 4 -> pushNarrow(type, value)
        else -> {
            if (type == NumberType.F64) {
                pushDouble(value)
                emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
            } else {
                pushLong(value)
            }
        }
    }
}

private fun LowerContext.bufferStore(
    operation: MemoryOperation,
    value: Operand,
) {

    emit.load(LocalKind.Reference, locals.memoryBuffer)
    emit.load(LocalKind.Int, locals.scratchInt)
    pushValueToStore(operation, value)

    when (operation.width) {
        1 -> {
            emit.insn(Instruction.IntToByte)
            emit.invokeVirtual(BYTE_BUFFER_PUT_BYTE)
        }
        2 -> {
            emit.insn(Instruction.IntToShort)
            emit.invokeVirtual(BYTE_BUFFER_PUT_SHORT)
        }
        4 -> emit.invokeVirtual(BYTE_BUFFER_PUT_INT)
        else -> emit.invokeVirtual(BYTE_BUFFER_PUT_LONG)
    }

    emit.insn(Instruction.Pop)
}

private fun LowerContext.outOfBounds(
    access: MemoryAccess,
    pushAddress: LowerContext.() -> Unit,
): Label {

    if (!module.options.stacktraces) {
        return trapLabel(MEMORY_OUT_OF_BOUNDS)
    }

    val origin = position
    return emit.label().also { label ->
        outOfLine += {
            emit.place(label)
            markSite(origin)
            trapAccess(access, pushAddress)
        }
    }
}

private fun LowerContext.accessOutOfBounds(
    access: MemoryAccess,
    pushAddress: LowerContext.() -> Unit,
) = if (module.options.stacktraces) trapAccess(access, pushAddress) else trap(MEMORY_OUT_OF_BOUNDS)

private fun LowerContext.trapAccess(
    access: MemoryAccess,
    pushAddress: LowerContext.() -> Unit,
) {
    pushResource(Resource.Memory(access.memory.index))
    emit.int(if (access.value == null) MEMORY_ACCESS_READ else MEMORY_ACCESS_WRITE)
    pushAddress()
    emit.int(access.operation.width)
    trap(MEMORY_ACCESS_OUT_OF_BOUNDS)
}

private fun LowerContext.pushUnsignedAddress(
    address: Operand,
    offset: Long,
) {
    pushInt(address)
    widenUnsigned(offset)
}

private fun LowerContext.pushUnsignedScratch(
    offset: Long,
) {
    emit.load(LocalKind.Int, locals.scratchInt)
    widenUnsigned(offset)
}

private fun LowerContext.widenUnsigned(
    offset: Long,
) {
    emit.insn(Instruction.IntToLong)
    emit.long(0xFFFF_FFFFL)
    emit.insn(Instruction.AndLong)
    if (offset == 0L) return
    emit.long(offset)
    emit.insn(Instruction.AddLong)
}

private fun LowerContext.loadShort(signed: Boolean) {

    pushUnsafeAddress()
    emit.invokeVirtual(UNSAFE_GET_INT)
    if (signed) {
        emit.int(16)
        emit.insn(Instruction.ShlInt)
        emit.int(16)
        emit.insn(Instruction.ShrInt)
    } else {
        mask(0xFFFF)
    }
}

private fun LowerContext.inlineStore(
    operation: MemoryOperation,
    value: Operand,
) {

    pushValueToStore(operation, value)

    when (operation.width) {
        1 -> {
            emit.store(LocalKind.Int, locals.scratchValue)
            storeByte(0)
        }
        2 -> {
            emit.store(LocalKind.Int, locals.scratchValue)
            storeByte(0)
            storeByte(1)
        }
        4 -> {
            emit.store(LocalKind.Int, locals.scratchValue)
            pushUnsafeAddress()
            emit.load(LocalKind.Int, locals.scratchValue)
            emit.invokeVirtual(UNSAFE_PUT_INT)
        }
        else -> {
            emit.store(LocalKind.Long, locals.scratchLong(0))
            pushUnsafeAddress()
            emit.load(LocalKind.Long, locals.scratchLong(0))
            emit.invokeVirtual(UNSAFE_PUT_LONG)
        }
    }
}

private fun LowerContext.pushNarrow(
    type: NumberType,
    value: Operand,
) {
    when (type) {
        NumberType.F32 -> {
            pushFloat(value)
            emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
        }
        else -> pushInt(value)
    }
}

private fun LowerContext.loadByte(
    index: Int,
) {
    pushUnsafeAddress(index)
    emit.invokeVirtual(UNSAFE_GET_BYTE)
}

private fun LowerContext.storeByte(
    index: Int,
) {
    pushUnsafeAddress(index)
    emit.load(LocalKind.Int, locals.scratchValue)
    if (index != 0) {
        emit.int(index * 8)
        emit.insn(Instruction.UshrInt)
    }
    emit.insn(Instruction.IntToByte)
    emit.invokeVirtual(UNSAFE_PUT_BYTE)
}

private fun LowerContext.mask(
    bits: Int,
) {
    emit.int(bits)
    emit.insn(Instruction.AndInt)
}

private fun LowerContext.loadInt() {
    pushUnsafeAddress()
    emit.invokeVirtual(UNSAFE_GET_INT)
}

private fun LowerContext.loadLong() {
    pushUnsafeAddress()
    emit.invokeVirtual(UNSAFE_GET_LONG)
}

private fun LowerContext.pushUnsafeAddress(
    index: Int = 0,
) {
    emit.load(LocalKind.Reference, locals.unsafe)
    emit.load(LocalKind.Reference, locals.memoryBytes)
    emit.load(LocalKind.Long, locals.byteArrayBase)
    emit.load(LocalKind.Int, locals.scratchInt)
    if (index != 0) {
        emit.int(index)
        emit.insn(Instruction.AddInt)
    }
    emit.insn(Instruction.IntToLong)
    emit.insn(Instruction.AddLong)
}

private fun LowerContext.memoryCopy(
    copy: BulkMemory.Copy,
) {
    pushResource(Resource.Memory(copy.source.index))
    pushResource(Resource.Memory(copy.destination.index))
    pushInt(copy.sourceOffset)
    pushInt(copy.destinationOffset)
    pushInt(copy.count)
    emit.invokeStatic(MEMORY_COPY)
}

private fun LowerContext.memoryFill(
    fill: BulkMemory.Fill,
) {
    pushResource(Resource.Memory(fill.memory.index))
    pushInt(fill.offset)
    pushInt(fill.value)
    pushInt(fill.count)
    emit.invokeStatic(MEMORY_FILL)
}

private fun descriptor(
    type: NumberType,
): String = when (type) {
    NumberType.I32 -> "I"
    NumberType.I64 -> "J"
    NumberType.F32 -> "F"
    NumberType.F64 -> "D"
    else -> throw Unsupported("$type memory accesses")
}
