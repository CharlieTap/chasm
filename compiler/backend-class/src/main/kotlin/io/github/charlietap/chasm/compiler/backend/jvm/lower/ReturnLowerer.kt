package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.FRAME
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RESULT_REFERENCES
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

internal fun LowerContext.ret(
    results: List<Operand> = List(resultCount) { Operand.Slot(it) },
) {
    if (chunk != null) return chunkReturn(results)
    when (resultDescriptor) {
        "V" -> emit.returnVoid()
        "I" -> {
            pushInt(results[0])
            emit.returnValue(LocalKind.Int)
        }
        "F" -> {
            pushFloat(results[0])
            emit.returnValue(LocalKind.Float)
        }
        "D" -> {
            pushDouble(results[0])
            emit.returnValue(LocalKind.Double)
        }
        "J" -> {
            pushLong(results[0])
            emit.returnValue(LocalKind.Long)
        }
        OBJECT_TYPE -> {
            pushObject(results[0])
            emit.returnValue(LocalKind.Reference)
        }
        else -> {
            val types = type.results.types
            if (types.any { result -> result is ValueType.Reference }) {
                pushContext()
                emit.int(resultCount)
                emit.invokeStatic(RESULT_REFERENCES)
                types.forEachIndexed { index, result ->
                    if (result is ValueType.Reference) {
                        emit.insn(Instruction.Dup)
                        emit.int(index)
                        pushObject(results[index])
                        emit.insn(Instruction.ArrayStoreReference)
                    }
                }
                emit.insn(Instruction.Pop)
            }
            emit.int(resultCount)
            emit.newLongArray()
            types.forEachIndexed { index, result ->
                if (result !is ValueType.Reference) {
                    emit.insn(Instruction.Dup)
                    emit.int(index)
                    pushLong(results[index])
                    emit.insn(Instruction.ArrayStoreLong)
                }
            }
            emit.returnValue(LocalKind.Reference)
        }
    }
}

private fun LowerContext.chunkReturn(
    results: List<Operand>,
) {
    val types = type.results.types
    if (types.any { result -> result !is ValueType.Reference }) {
        pushContext()
        emit.invokeStatic(FRAME)
        emit.store(LocalKind.Reference, locals.scratchValues)
    }
    results.forEachIndexed { index, result ->
        if (types[index] is ValueType.Reference) {
            emit.load(LocalKind.Reference, locals.objectFrame)
            emit.int(index)
            pushObject(result)
            emit.insn(Instruction.ArrayStoreReference)
        } else {
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.load(LocalKind.Int, locals.frameBase)
            emit.int(index)
            emit.insn(Instruction.AddInt)
            pushLong(result)
            emit.insn(Instruction.ArrayStoreLong)
        }
    }
    emit.int(Chunk.RETURN)
    emit.returnValue(LocalKind.Int)
}

internal fun LowerContext.returnNothing() {
    if (chunk != null) {
        emit.int(Chunk.LEAVE_WITHOUT_RESULT)
        return emit.returnValue(LocalKind.Int)
    }
    when (resultDescriptor) {
        "V" -> emit.returnVoid()
        "I" -> {
            emit.int(0)
            emit.returnValue(LocalKind.Int)
        }
        "F" -> {
            emit.float(0)
            emit.returnValue(LocalKind.Float)
        }
        "D" -> {
            emit.double(0L)
            emit.returnValue(LocalKind.Double)
        }
        "J" -> {
            emit.long(0L)
            emit.returnValue(LocalKind.Long)
        }
        else -> {
            emit.insn(Instruction.PushNull)
            emit.returnValue(LocalKind.Reference)
        }
    }
}

internal fun LowerContext.trap(
    method: MethodRef,
) {
    emit.invokeStatic(method)
    emit.insn(Instruction.Pop)
    emit.insn(Instruction.PushNull)
    emit.throwValue()
}

internal fun LowerContext.trapLabel(method: MethodRef): Label {

    val shared = !module.options.stacktraces
    if (shared) {
        sharedTrapLabels[method]?.let { label -> return label }
    }

    val label = emit.label()
    if (shared) {
        sharedTrapLabels[method] = label
    }

    val origin = position
    val originFusedPart = fusedPart
    outOfLine += {
        emit.place(label)
        emit.enterSiteScope(origin, originFusedPart)
        trap(method)
    }

    return label
}
