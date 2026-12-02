package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.CALL_INDIRECT_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CALL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CALL_REFERENCE_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.COMPLETE_TAIL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FUNCTION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION_ENTRY
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_INDIRECT_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.PENDING_TAIL_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_TARGET
import io.github.charlietap.chasm.compiler.backend.abi.RESULT_REFERENCES
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.returnDescriptor
import io.github.charlietap.chasm.compiler.backend.abi.takesArgumentArray
import io.github.charlietap.chasm.compiler.backend.abi.takesReferenceArray
import io.github.charlietap.chasm.compiler.backend.abi.valueDescriptor
import io.github.charlietap.chasm.compiler.backend.analysis.form.CallSite
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.function.CallAftermath
import io.github.charlietap.chasm.compiler.backend.function.CallKind
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.ValueType
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes

internal fun LowerContext.lowerCall(
    instruction: ControlInstruction,
) {
    val call = checkNotNull(forms.callSite(position))
    val calls = facts.plan.calls
    when (calls.kind(position)) {
        CallKind.Direct -> directCall(calls.callee(position), call)
        CallKind.TypedIndirect -> typedIndirectCall(instruction, call)
        CallKind.TypedReference -> typedReferenceCall(instruction, call)
        else -> bridgeCall(instruction, call)
    }
}

private fun LowerContext.bridgeCall(
    instruction: ControlInstruction,
    call: CallSite,
) {
    when (instruction) {
        is ControlInstruction.Call -> runtimeCall(call) {
            pushResource(Resource.Function(instruction.function.index))
            CALL_OBJECTS
        }
        is ControlInstruction.CallIndirectI -> runtimeCall(call) {
            pushResource(Resource.ReferenceTable(instruction.table.index))
            pushResource(Resource.RuntimeType(instruction.type.index))
            emit.int(instruction.elementIndex)
            CALL_INDIRECT_OBJECTS
        }
        is ControlInstruction.CallIndirectS -> runtimeCall(call) {
            pushResource(Resource.ReferenceTable(instruction.table.index))
            pushResource(Resource.RuntimeType(instruction.type.index))
            pushInt(Operand.Slot(instruction.elementIndexSlot))
            CALL_INDIRECT_OBJECTS
        }
        is ControlInstruction.CallRefS -> runtimeCall(call) {
            pushObject(Operand.Slot(instruction.functionSlot))
            CALL_REFERENCE_OBJECTS
        }
        else -> unsupported(instruction)
    }
}

private fun LowerContext.typedIndirectCall(
    instruction: ControlInstruction,
    call: CallSite,
) {

    val signature = facts.plan.calls.signature(position)
    val miss = emit.label()
    val done = emit.label()
    pushContext()
    when (instruction) {
        is ControlInstruction.CallIndirectI -> {
            pushResource(Resource.ReferenceTable(instruction.table.index))
            pushResource(Resource.RuntimeType(instruction.type.index))
            emit.int(instruction.elementIndex)
        }
        is ControlInstruction.CallIndirectS -> {
            pushResource(Resource.ReferenceTable(instruction.table.index))
            pushResource(Resource.RuntimeType(instruction.type.index))
            pushInt(Operand.Slot(instruction.elementIndexSlot))
        }
        else -> unsupported(instruction)
    }
    emit.invokeStatic(MANAGED_INDIRECT_FUNCTION)
    emit.insn(Opcodes.DUP)
    emit.store(Opcodes.ASTORE, locals.scratchObject)
    emit.getField(MANAGED_FUNCTION_ENTRY)
    typedTarget(call, signature, miss, done)
    emit.place(miss, OBJECT_TYPE.removePrefix("L").removeSuffix(";"))
    emit.insn(Opcodes.POP)
    runtimeCall(call) {
        emit.load(Opcodes.ALOAD, locals.scratchObject)
        emit.type(Opcodes.CHECKCAST, MANAGED_FUNCTION)
        emit.getField(MANAGED_FUNCTION_INSTANCE)
        CALL_OBJECTS
    }
    emit.place(done)
}

private fun LowerContext.typedReferenceCall(
    instruction: ControlInstruction,
    call: CallSite,
) {

    if (instruction !is ControlInstruction.CallRefS) {
        return unsupported(instruction)
    }
    val signature = facts.plan.calls.signature(position)
    val miss = emit.label()
    val done = emit.label()
    pushObject(Operand.Slot(instruction.functionSlot))
    emit.invokeStatic(REFERENCE_TARGET)
    typedTarget(call, signature, miss, done)
    emit.place(miss, OBJECT_TYPE.removePrefix("L").removeSuffix(";"))
    emit.insn(Opcodes.POP)
    bridgeCall(instruction, call)
    emit.place(done)
}

private fun LowerContext.typedTarget(
    call: CallSite,
    signature: SignatureId,
    miss: Label,
    done: Label,
) {
    emit.insn(Opcodes.DUP)
    emit.type(Opcodes.INSTANCEOF, module.plan.signatures.signatureClass(signature))
    emit.jump(Opcodes.IFEQ, miss)
    emit.type(Opcodes.CHECKCAST, module.plan.signatures.signatureClass(signature))
    pushContext()
    emit.load(Opcodes.ILOAD, Locals.DEPTH)
    pushCallArguments(call.type, call.arguments())
    emit.invokeVirtual(module.plan.signatures.typedCall(signature))
    afterCall(call, facts.plan.calls.aftermath(position))
    emit.jump(Opcodes.GOTO, done)
}

private fun LowerContext.directCall(
    callee: FunctionIndex,
    call: CallSite,
) {
    emit.load(Opcodes.ALOAD, Locals.BINDING)
    pushContext()
    emit.load(Opcodes.ILOAD, Locals.DEPTH)
    pushCallArguments(call.type, call.arguments())
    emit.invokeStatic(module.functionMethod(callee))
    afterCall(call, facts.plan.calls.aftermath(position))
}

private fun LowerContext.pushCallArguments(
    type: FunctionType,
    arguments: List<Operand>,
) {
    if (takesArgumentArray(type)) {
        pushArgumentArrays(type, arguments)
    } else {
        pushArguments(type, arguments)
    }
}

private fun LowerContext.afterCall(
    call: CallSite,
    aftermath: CallAftermath,
) {

    val grows = aftermath.refreshesMemory
    val checksUnwinding = aftermath.pollsUnwinding
    val checksPendingTailCall = aftermath.pollsTailCall

    val type = call.type
    if (!checksPendingTailCall && !checksUnwinding) {
        storeResults(type, call.resultBase)
        if (grows) refreshMemory()
        return
    }

    val results = type.results.types.size
    val returns = returnDescriptor(type, OBJECT_TYPE)
    when (returns) {
        "V" -> Unit
        "[J" -> {
            emit.store(Opcodes.ASTORE, locals.scratchValues)
            loadResultReferences(type)
        }
        OBJECT_TYPE -> emit.store(Opcodes.ASTORE, locals.scratchObject)
        else -> {
            encode(returns)
            emit.store(Opcodes.LSTORE, locals.scratchLong(0))
        }
    }

    if (checksPendingTailCall) {
        val done = emit.label()
        pushContext()
        emit.getField(CONTEXT_TYPE, PENDING_TAIL_FIELD, FUNCTION_INSTANCE)
        emit.jump(Opcodes.IFNULL, done)
        newLanes(maxOf(results, 1), references = type.results.types.any { result -> result is ValueType.Reference })
        pushContext()
        emit.load(Opcodes.ALOAD, locals.scratchValues)
        emit.load(Opcodes.ALOAD, locals.scratchReferences)
        emit.load(Opcodes.ILOAD, Locals.DEPTH)
        emit.invokeStatic(COMPLETE_TAIL_OBJECTS)
        if (returns == OBJECT_TYPE) {
            emit.load(Opcodes.ALOAD, locals.scratchReferences)
            emit.int(0)
            emit.insn(Opcodes.AALOAD)
            emit.store(Opcodes.ASTORE, locals.scratchObject)
        } else if (results == 1) {
            emit.load(Opcodes.ALOAD, locals.scratchValues)
            emit.int(0)
            emit.insn(Opcodes.LALOAD)
            emit.store(Opcodes.LSTORE, locals.scratchLong(0))
        }
        if (!checksUnwinding) {
            unwindCheck()
        }
        emit.place(done)
    }

    if (checksUnwinding) {
        unwindCheck()
    }

    when {
        results == 0 -> Unit
        returns == OBJECT_TYPE -> {
            emit.load(Opcodes.ALOAD, locals.scratchObject)
            storeObject(call.resultBase)
        }
        results == 1 -> {
            emit.load(Opcodes.LLOAD, locals.scratchLong(0))
            storeLong(call.resultBase)
        }
        else -> storeLaneResults(type, call.resultBase)
    }

    if (grows) refreshMemory()
}

private inline fun LowerContext.runtimeCall(
    call: CallSite,
    target: () -> MethodRef,
) {
    packBorrowedArguments(call.type, call.arguments())
    pushContext()
    pushResource(Resource.Instance)
    val method = target()
    emit.load(Opcodes.ALOAD, locals.scratchValues)
    emit.load(Opcodes.ALOAD, locals.scratchReferences)
    emit.load(Opcodes.ILOAD, Locals.DEPTH)
    emit.invokeStatic(method)
    unwindCheck()
    storeLaneResults(call.type, call.resultBase)
    refreshMemory()
}

internal fun LowerContext.pushArguments(
    type: FunctionType,
    arguments: List<Operand>,
) {
    type.params.types.forEachIndexed { index, parameter ->
        val argument = arguments[index]
        when (valueDescriptor(parameter, OBJECT_TYPE)) {
            "I" -> pushInt(argument)
            "F" -> pushFloat(argument)
            "D" -> pushDouble(argument)
            OBJECT_TYPE -> pushObject(argument)
            else -> pushLong(argument)
        }
    }
}

private fun LowerContext.pushArgumentArrays(
    type: FunctionType,
    arguments: List<Operand>,
) {

    val parameters = type.params.types
    val referenceArray = takesReferenceArray(type, OBJECT_TYPE)

    emit.int(arguments.size)
    emit.newLongArray()
    arguments.forEachIndexed { index, argument ->
        if (referenceArray && parameters[index] is ValueType.Reference) {
            return@forEachIndexed
        }
        emit.insn(Opcodes.DUP)
        emit.int(index)
        pushLong(argument)
        emit.insn(Opcodes.LASTORE)
    }

    if (!referenceArray) {
        return
    }

    emit.int(arguments.size)
    emit.newObjectArray()
    arguments.forEachIndexed { index, argument ->
        if (parameters[index] !is ValueType.Reference) {
            return@forEachIndexed
        }
        emit.insn(Opcodes.DUP)
        emit.int(index)
        pushObject(argument)
        emit.insn(Opcodes.AASTORE)
    }
}

internal fun LowerContext.storeResults(
    type: FunctionType,
    base: Int,
) {
    when (returnDescriptor(type, OBJECT_TYPE)) {
        "V" -> Unit
        "I" -> storeInt(base)
        "F" -> storeFloat(base)
        "D" -> storeDouble(base)
        "J" -> storeLong(base)
        OBJECT_TYPE -> storeObject(base)
        else -> {
            emit.store(Opcodes.ASTORE, locals.scratchValues)
            loadResultReferences(type)
            storeLaneResults(type, base)
        }
    }
}

private fun LowerContext.loadResultReferences(
    type: FunctionType,
) {
    val results = type.results.types
    if (results.none { result -> result is ValueType.Reference }) {
        return
    }
    pushContext()
    emit.int(results.size)
    emit.invokeStatic(RESULT_REFERENCES)
    emit.store(Opcodes.ASTORE, locals.scratchReferences)
}

internal fun LowerContext.storeLaneResults(
    type: FunctionType,
    base: Int,
) {
    type.results.types.forEachIndexed { index, result ->
        if (result is ValueType.Reference) {
            emit.load(Opcodes.ALOAD, locals.scratchReferences)
            emit.int(index)
            emit.insn(Opcodes.AALOAD)
            storeObject(base + index)
        } else {
            emit.load(Opcodes.ALOAD, locals.scratchValues)
            emit.int(index)
            emit.insn(Opcodes.LALOAD)
            storeLong(base + index)
        }
    }
}

internal fun LowerContext.packBorrowedArguments(
    type: FunctionType,
    arguments: List<Operand>,
) {

    val parameters = type.params.types
    loadCallLane()
    emit.store(Opcodes.ASTORE, locals.scratchValues)
    if ((parameters + type.results.types).any { value -> value is ValueType.Reference }) {
        emit.int(maxOf(parameters.size, type.results.types.size, 1))
        emit.newObjectArray()
    } else {
        emit.insn(Opcodes.ACONST_NULL)
    }
    emit.store(Opcodes.ASTORE, locals.scratchReferences)
    storeArguments(parameters, arguments)
}

internal fun LowerContext.packOwnedArguments(
    type: FunctionType,
    arguments: List<Operand>,
) {

    val parameters = type.params.types
    newLanes(maxOf(parameters.size, type.results.types.size, 1), references = (parameters + type.results.types).any { value -> value is ValueType.Reference })
    storeArguments(parameters, arguments)
}

private fun LowerContext.storeArguments(
    parameters: List<ValueType>,
    arguments: List<Operand>,
) {
    arguments.forEachIndexed { index, argument ->
        if (parameters[index] is ValueType.Reference) {
            emit.load(Opcodes.ALOAD, locals.scratchReferences)
            emit.int(index)
            pushObject(argument)
            emit.insn(Opcodes.AASTORE)
        } else {
            emit.load(Opcodes.ALOAD, locals.scratchValues)
            emit.int(index)
            pushLong(argument)
            emit.insn(Opcodes.LASTORE)
        }
    }
}

private fun LowerContext.loadCallLane() {
    val ready = emit.label()
    emit.load(Opcodes.ALOAD, locals.callLane)
    emit.insn(Opcodes.DUP)
    emit.jump(Opcodes.IFNONNULL, ready)
    emit.insn(Opcodes.POP)
    emit.int(facts.lanes.valueWords)
    emit.newLongArray()
    emit.insn(Opcodes.DUP)
    emit.store(Opcodes.ASTORE, locals.callLane)
    emit.place(ready, "[J")
}

internal fun LowerContext.newLanes(
    size: Int,
    references: Boolean,
) {

    emit.int(size)
    emit.newLongArray()
    emit.store(Opcodes.ASTORE, locals.scratchValues)

    if (references) {
        emit.int(size)
        emit.newObjectArray()
    } else {
        emit.insn(Opcodes.ACONST_NULL)
    }
    emit.store(Opcodes.ASTORE, locals.scratchReferences)
}

internal fun LowerContext.encode(
    descriptor: String,
) {
    when (descriptor) {
        "I" -> emit.insn(Opcodes.I2L)
        "F" -> {
            emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
            emit.insn(Opcodes.I2L)
        }
        "D" -> emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    }
}
