package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.ARRAYCOPY
import io.github.charlietap.chasm.compiler.backend.abi.CLOSE_FRAME
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.FRAME
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.OPEN_FRAME
import io.github.charlietap.chasm.compiler.backend.abi.RESULT_REFERENCES
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.runtime.compiled.CHUNK_METHOD_SEPARATOR
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.klaas.CodeMark
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.LocalKind

internal class ChunkMethod(
    val name: String,
    val owner: String,
)

internal fun LowerContext.lowerDispatcher(
    chunks: List<ChunkMethod>,
    table: LongArray,
    frameCost: Int,
    dynamic: Map<Int, Int>,
    resetsSlots: Boolean,
): CodeMark {
    val scratchMark = initializeScratch()
    emit.long(0L)
    emit.store(LocalKind.Long, locals.frameSaved)
    emit.int(0)
    emit.store(LocalKind.Int, locals.frameBase)
    emit.insn(Instruction.PushNull)
    emit.store(LocalKind.Reference, locals.frameArray)

    chargeStackBudget(frameCost)

    pushContext()
    emit.int(frame.frameSlots)
    emit.invokeStatic(OPEN_FRAME)
    emit.insn(Instruction.Dup2)
    emit.store(LocalKind.Long, locals.frameSaved)
    emit.insn(Instruction.LongToInt)
    emit.store(LocalKind.Int, locals.frameBase)
    pushContext()
    emit.invokeStatic(FRAME)
    emit.store(LocalKind.Reference, locals.scratchValues)
    if (locals.holdsObjects) {
        emit.int(frame.frameSlots)
        emit.newObjectArray()
        emit.store(LocalKind.Reference, locals.objectFrame)
    }
    if (argumentArray) {
        emit.load(LocalKind.Reference, locals.parameterLocals[0])
        emit.int(0)
        emit.load(LocalKind.Reference, locals.scratchValues)
        emit.load(LocalKind.Int, locals.frameBase)
        emit.int(parameterCount)
        emit.invokeStatic(ARRAYCOPY)
    }
    if (argumentArray && referenceArray) {
        emit.load(LocalKind.Reference, locals.parameterLocals[1])
        emit.int(0)
        emit.load(LocalKind.Reference, locals.objectFrame)
        emit.int(0)
        emit.int(parameterCount)
        emit.invokeStatic(ARRAYCOPY)
    }
    if (!argumentArray) {
        parameterDescriptors.forEachIndexed { index, descriptor ->
            val local = locals.parameterLocals[index]
            if (descriptor == OBJECT_TYPE) {
                emit.load(LocalKind.Reference, locals.objectFrame)
                emit.int(index)
                emit.load(LocalKind.Reference, local)
                emit.insn(Instruction.ArrayStoreReference)
                return@forEachIndexed
            }
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.load(LocalKind.Int, locals.frameBase)
            emit.int(index)
            emit.insn(Instruction.AddInt)
            when (descriptor) {
                "I" -> emit.load(LocalKind.Int, local)
                "F" -> emit.load(LocalKind.Float, local)
                "D" -> emit.load(LocalKind.Double, local)
                else -> emit.load(LocalKind.Long, local)
            }
            encode(descriptor)
            emit.insn(Instruction.ArrayStoreLong)
        }
    }
    if (resetsSlots) {
        resetSlots(locals.scratchValues)
    }

    val continuation = locals.exitPosition
    emit.int(0)
    emit.store(LocalKind.Int, continuation)
    val loop = emit.label()
    val negative = emit.label()
    val unknown = emit.label()
    emit.place(loop)
    emit.load(LocalKind.Int, continuation)
    emit.branch(Condition.Negative, negative)
    val calls = labelTable(chunks.size) { emit.label() }
    val entry = locals.scratchInt
    emit.load(LocalKind.Int, continuation)
    emit.int(table.size)
    emit.branch(Condition.IntNotLess, unknown)
    pushLongs(table)
    emit.load(LocalKind.Int, continuation)
    emit.insn(Instruction.ArrayLoadLong)
    emit.insn(Instruction.LongToInt)
    emit.insn(Instruction.Dup)
    emit.int(ENTRY_MASK)
    emit.insn(Instruction.AndInt)
    emit.store(LocalKind.Int, entry)
    emit.int(ENTRY_BITS)
    emit.insn(Instruction.UshrInt)
    emit.tableSwitch(0, unknown, calls)

    chunks.forEachIndexed { index, chunk ->
        emit.place(calls[index])
        emit.load(LocalKind.Reference, Locals.BINDING)
        pushContext()
        emit.load(LocalKind.Int, Locals.DEPTH)
        emit.load(LocalKind.Int, locals.frameBase)
        emit.load(LocalKind.Int, entry)
        emit.load(LocalKind.Reference, locals.objectFrame)
        emit.invokeStatic(MethodRef(chunk.owner, chunk.name, listOf(module.bindingType, CONTEXT_TYPE, "I") + CHUNK_ARGUMENTS, "I"))
        emit.store(LocalKind.Int, continuation)
        emit.goto(loop)
    }

    emit.place(negative)
    val returns = emit.label()
    val nothing = emit.label()
    emit.load(LocalKind.Int, continuation)
    emit.int(Chunk.RETURN)
    emit.branch(Condition.IntEqual, returns)
    emit.load(LocalKind.Int, continuation)
    emit.int(Chunk.LEAVE_WITHOUT_RESULT)
    emit.branch(Condition.IntEqual, nothing)
    if (dynamic.isNotEmpty()) {
        val table = LongArray(dynamic.keys.max() + 1) { -1L }
        dynamic.forEach { (position, id) -> table[position] = id.toLong() }
        pushLongs(table)
        emit.int(Chunk.DYNAMIC_EXIT_BASE)
        emit.load(LocalKind.Int, continuation)
        emit.insn(Instruction.SubInt)
        emit.insn(Instruction.ArrayLoadLong)
        emit.insn(Instruction.LongToInt)
        emit.insn(Instruction.Dup)
        emit.store(LocalKind.Int, continuation)
        emit.branch(Condition.NotNegative, loop)
    }
    emit.place(unknown)
    trap(UNREACHABLE)

    emit.place(returns)
    returnFromFrame()
    emit.place(nothing)
    closeFrame()
    returnNothing()

    return scratchMark
}

private fun LowerContext.returnFromFrame() {
    pushContext()
    emit.invokeStatic(FRAME)
    emit.store(LocalKind.Reference, locals.scratchValues)
    when (resultDescriptor) {
        "V" -> {
            closeFrame()
            emit.returnVoid()
        }
        "[J" -> {
            val types = type.results.types
            if (types.any { result -> result is ValueType.Reference }) {
                pushContext()
                emit.int(resultCount)
                emit.invokeStatic(RESULT_REFERENCES)
                emit.store(LocalKind.Reference, locals.scratchReferences)
            }
            emit.int(resultCount)
            emit.newLongArray()
            emit.store(LocalKind.Reference, locals.scratchObject)
            types.forEachIndexed { index, result ->
                if (result is ValueType.Reference) {
                    emit.load(LocalKind.Reference, locals.scratchReferences)
                    emit.int(index)
                    emit.load(LocalKind.Reference, locals.objectFrame)
                    emit.int(index)
                    emit.insn(Instruction.ArrayLoadReference)
                    emit.insn(Instruction.ArrayStoreReference)
                } else {
                    emit.load(LocalKind.Reference, locals.scratchObject)
                    emit.checkCast("[J")
                    emit.int(index)
                    frameValue(index)
                    emit.insn(Instruction.ArrayStoreLong)
                }
            }
            closeFrame()
            emit.load(LocalKind.Reference, locals.scratchObject)
            emit.checkCast("[J")
            emit.returnValue(LocalKind.Reference)
        }
        OBJECT_TYPE -> {
            closeFrame()
            emit.load(LocalKind.Reference, locals.objectFrame)
            emit.int(0)
            emit.insn(Instruction.ArrayLoadReference)
            emit.returnValue(LocalKind.Reference)
        }
        else -> {
            frameValue(0)
            when (resultDescriptor) {
                "I" -> emit.insn(Instruction.LongToInt)
                "F" -> {
                    emit.insn(Instruction.LongToInt)
                    emit.invokeStatic(INT_BITS_TO_FLOAT)
                }
                "D" -> emit.invokeStatic(LONG_BITS_TO_DOUBLE)
            }
            closeFrame()
            emit.returnValue(
                when (resultDescriptor) {
                    "I" -> LocalKind.Int
                    "F" -> LocalKind.Float
                    "D" -> LocalKind.Double
                    else -> LocalKind.Long
                },
            )
        }
    }
}

private fun LowerContext.frameValue(
    slot: Int,
) {
    emit.load(LocalKind.Reference, locals.scratchValues)
    emit.load(LocalKind.Int, locals.frameBase)
    emit.int(slot)
    emit.insn(Instruction.AddInt)
    emit.insn(Instruction.ArrayLoadLong)
}

private fun LowerContext.closeFrame() {
    pushContext()
    emit.load(LocalKind.Long, locals.frameSaved)
    emit.invokeStatic(CLOSE_FRAME)
}

internal fun chunkName(
    functionName: String,
    index: Int,
) = "$functionName$CHUNK_METHOD_SEPARATOR$index"

internal const val ENTRY_BITS = 16

internal const val ENTRY_MASK = 0xFFFF
