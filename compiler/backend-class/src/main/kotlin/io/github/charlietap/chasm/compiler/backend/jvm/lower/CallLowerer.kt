package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.CALL_INDIRECT_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CALL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CALL_REFERENCE_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.COMPLETE_TAIL_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_PENDING_TAIL
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION_ENTRY
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_INDIRECT_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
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
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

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
    emit.insn(Instruction.Dup)
    emit.store(LocalKind.Reference, locals.scratchObject)
    emit.getField(MANAGED_FUNCTION_ENTRY)
    typedTarget(call, signature, miss, done)
    emit.place(miss, emit.frameType(OBJECT_TYPE))
    emit.insn(Instruction.Pop)
    runtimeCall(call) {
        emit.load(LocalKind.Reference, locals.scratchObject)
        emit.checkCast(MANAGED_FUNCTION)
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
    emit.place(miss, emit.frameType(OBJECT_TYPE))
    emit.insn(Instruction.Pop)
    bridgeCall(instruction, call)
    emit.place(done)
}

private fun LowerContext.typedTarget(
    call: CallSite,
    signature: SignatureId,
    miss: Label,
    done: Label,
) {
    emit.insn(Instruction.Dup)
    emit.instanceOf(module.plan.signatures.signatureClass(signature))
    emit.branch(Condition.Zero, miss)
    emit.checkCast(module.plan.signatures.signatureClass(signature))
    pushContext()
    emit.load(LocalKind.Int, Locals.DEPTH)
    pushCallArguments(call.type, call.arguments())
    emit.invokeVirtual(module.plan.signatures.typedCall(signature))
    afterCall(call, facts.plan.calls.aftermath(position))
    emit.goto(done)
}

private fun LowerContext.directCall(
    callee: FunctionIndex,
    call: CallSite,
) {
    emit.load(LocalKind.Reference, Locals.BINDING)
    pushContext()
    emit.load(LocalKind.Int, Locals.DEPTH)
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
            emit.store(LocalKind.Reference, locals.scratchValues)
            loadResultReferences(type)
        }
        OBJECT_TYPE -> emit.store(LocalKind.Reference, locals.scratchObject)
        else -> {
            encode(returns)
            emit.store(LocalKind.Long, locals.scratchLong(0))
        }
    }

    if (checksPendingTailCall) {
        val done = emit.label()
        pushContext()
        emit.getField(CONTEXT_PENDING_TAIL)
        emit.branch(Condition.Null, done)
        newLanes(maxOf(results, 1), references = type.results.types.any { result -> result is ValueType.Reference })
        pushContext()
        emit.load(LocalKind.Reference, locals.scratchValues)
        emit.load(LocalKind.Reference, locals.scratchReferences)
        emit.load(LocalKind.Int, Locals.DEPTH)
        emit.invokeStatic(COMPLETE_TAIL_OBJECTS)
        if (returns == OBJECT_TYPE) {
            emit.load(LocalKind.Reference, locals.scratchReferences)
            emit.int(0)
            emit.insn(Instruction.ArrayLoadReference)
            emit.store(LocalKind.Reference, locals.scratchObject)
        } else if (results == 1) {
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.int(0)
            emit.insn(Instruction.ArrayLoadLong)
            emit.store(LocalKind.Long, locals.scratchLong(0))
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
            emit.load(LocalKind.Reference, locals.scratchObject)
            storeObject(call.resultBase)
        }
        results == 1 -> {
            emit.load(LocalKind.Long, locals.scratchLong(0))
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
    emit.load(LocalKind.Reference, locals.scratchValues)
    emit.load(LocalKind.Reference, locals.scratchReferences)
    emit.load(LocalKind.Int, Locals.DEPTH)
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
        emit.insn(Instruction.Dup)
        emit.int(index)
        pushLong(argument)
        emit.insn(Instruction.ArrayStoreLong)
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
        emit.insn(Instruction.Dup)
        emit.int(index)
        pushObject(argument)
        emit.insn(Instruction.ArrayStoreReference)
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
            emit.store(LocalKind.Reference, locals.scratchValues)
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
    emit.store(LocalKind.Reference, locals.scratchReferences)
}

internal fun LowerContext.storeLaneResults(
    type: FunctionType,
    base: Int,
) {
    type.results.types.forEachIndexed { index, result ->
        if (result is ValueType.Reference) {
            emit.load(LocalKind.Reference, locals.scratchReferences)
            emit.int(index)
            emit.insn(Instruction.ArrayLoadReference)
            storeObject(base + index)
        } else {
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.int(index)
            emit.insn(Instruction.ArrayLoadLong)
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
    emit.store(LocalKind.Reference, locals.scratchValues)
    if ((parameters + type.results.types).any { value -> value is ValueType.Reference }) {
        emit.int(maxOf(parameters.size, type.results.types.size, 1))
        emit.newObjectArray()
    } else {
        emit.insn(Instruction.PushNull)
    }
    emit.store(LocalKind.Reference, locals.scratchReferences)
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
            emit.load(LocalKind.Reference, locals.scratchReferences)
            emit.int(index)
            pushObject(argument)
            emit.insn(Instruction.ArrayStoreReference)
        } else {
            emit.load(LocalKind.Reference, locals.scratchValues)
            emit.int(index)
            pushLong(argument)
            emit.insn(Instruction.ArrayStoreLong)
        }
    }
}

private fun LowerContext.loadCallLane() {
    val ready = emit.label()
    emit.load(LocalKind.Reference, locals.callLane)
    emit.insn(Instruction.Dup)
    emit.branch(Condition.NotNull, ready)
    emit.insn(Instruction.Pop)
    emit.int(facts.lanes.valueWords)
    emit.newLongArray()
    emit.insn(Instruction.Dup)
    emit.store(LocalKind.Reference, locals.callLane)
    emit.place(ready, emit.frameType("[J"))
}

internal fun LowerContext.newLanes(
    size: Int,
    references: Boolean,
) {

    emit.int(size)
    emit.newLongArray()
    emit.store(LocalKind.Reference, locals.scratchValues)

    if (references) {
        emit.int(size)
        emit.newObjectArray()
    } else {
        emit.insn(Instruction.PushNull)
    }
    emit.store(LocalKind.Reference, locals.scratchReferences)
}

internal fun LowerContext.encode(
    descriptor: String,
) {
    when (descriptor) {
        "I" -> emit.insn(Instruction.IntToLong)
        "F" -> {
            emit.invokeStatic(FLOAT_TO_RAW_INT_BITS)
            emit.insn(Instruction.IntToLong)
        }
        "D" -> emit.invokeStatic(DOUBLE_TO_RAW_LONG_BITS)
    }
}
