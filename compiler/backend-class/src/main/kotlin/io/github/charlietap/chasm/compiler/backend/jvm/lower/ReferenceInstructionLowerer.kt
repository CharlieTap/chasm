package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.ReferenceInstruction
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.compiler.backend.abi.CAST_FAILED
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_ARRAY_RTT
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_STRUCT_RTT
import io.github.charlietap.chasm.compiler.backend.abi.FUNCTION_MATCHES
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.NULL_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_DEPTH
import io.github.charlietap.chasm.compiler.backend.abi.RTT_SUPERTYPES
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.SAME_I31
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.slot
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTest
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

internal fun lowerReferenceInstruction(
    instruction: ReferenceInstruction,
    context: LowerContext,
) {
    when (instruction) {
        is ReferenceInstruction.RefIsNullS -> context.booleanResult(instruction.destinationSlot) { holds ->
            context.branchOnNull(slot(instruction.valueSlot), isNull = true, holds)
        }
        is ReferenceInstruction.RefAsNonNullS -> context.refAsNonNull(instruction.valueSlot, instruction.destinationSlot)
        is ReferenceInstruction.RefNullS -> {
            context.emit.insn(Instruction.PushNull)
            context.storeObject(instruction.destinationSlot)
        }
        is ReferenceInstruction.RefFuncS -> {
            context.pushResource(Resource.FunctionObject(instruction.function.index))
            context.storeObject(instruction.destinationSlot)
        }
        is ReferenceInstruction.RefEqSs -> context.booleanResult(instruction.destinationSlot) { holds ->
            context.pushObject(slot(instruction.reference1Slot))
            context.pushObject(slot(instruction.reference2Slot))
            context.emit.branch(Condition.SameReference, holds)
            if (instruction.mayBeI31) {
                context.pushObject(slot(instruction.reference1Slot))
                context.pushObject(slot(instruction.reference2Slot))
                context.emit.invokeStatic(SAME_I31)
                context.emit.branch(Condition.NotZero, holds)
            }
        }
        is ReferenceInstruction.RefCastS -> context.refCast(instruction.referenceSlot, instruction.typeTest, instruction.destinationSlot)
        is ReferenceInstruction.RefTestS -> context.booleanResult(instruction.destinationSlot) { holds ->
            context.branchOnType(slot(instruction.referenceSlot), instruction.typeTest, holds)
        }
    }
}

private fun LowerContext.refAsNonNull(
    valueSlot: Int,
    destination: Int,
) {

    branchOnNull(slot(valueSlot), isNull = true, trapLabel(NULL_REFERENCE))

    if (valueSlot != destination) {
        pushObject(slot(valueSlot))
        storeObject(destination)
    }
}

private fun LowerContext.refCast(
    referenceSlot: Int,
    type: ReferenceType,
    destination: Int,
) {

    val matches = emit.label()
    branchOnType(slot(referenceSlot), type, matches)
    trap(CAST_FAILED)
    emit.place(matches)

    if (referenceSlot != destination) {
        pushObject(slot(referenceSlot))
        storeObject(destination)
    }
}

internal fun LowerContext.branchOnType(
    reference: Operand,
    type: ReferenceType,
    matches: Label,
) {

    val fails = emit.label()
    pushObject(reference)
    emit.branch(Condition.Null, if (type.nullable) matches else fails)

    when (val test = module.referenceTests.test(type.heapType)) {
        ReferenceTest.Always -> emit.goto(matches)
        ReferenceTest.Never -> Unit
        ReferenceTest.NotFunction -> {
            branchOnInstance(reference, MANAGED_FUNCTION, fails)
            emit.goto(matches)
        }
        is ReferenceTest.InstanceOf -> branchOnInstance(reference, test.descriptor, matches)
        is ReferenceTest.Defined -> branchOnRtt(reference, test.typeIndex, matches, fails)
        is ReferenceTest.FunctionType -> {
            pushContext()
            pushObject(reference)
            pushResource(Resource.RuntimeType(test.typeIndex))
            emit.invokeStatic(FUNCTION_MATCHES)
            emit.branch(Condition.NotZero, matches)
        }
    }

    emit.place(fails)
}

private fun LowerContext.branchOnInstance(
    reference: Operand,
    descriptor: String,
    target: Label,
) {
    pushObject(reference)
    emit.instanceOf(descriptor)
    emit.branch(Condition.NotZero, target)
}

private fun LowerContext.branchOnRtt(
    reference: Operand,
    typeIndex: Int,
    matches: Label,
    fails: Label,
) {

    val test = module.rttTests.test(typeIndex)
    pushObject(reference)
    emit.instanceOf(test.baseClass)
    emit.branch(Condition.Zero, fails)

    pushObject(reference)
    emit.checkCast(test.baseClass)
    emit.getField(if (test.baseClass == COMPILED_STRUCT) COMPILED_STRUCT_RTT else COMPILED_ARRAY_RTT)

    if (test.final) {
        pushResource(Resource.Rtt(typeIndex))
        emit.branch(Condition.SameReference, matches)
        return
    }

    if (test.depth > 0) {
        emit.store(LocalKind.Reference, locals.scratchRtt)
        emit.load(LocalKind.Reference, locals.scratchRtt)
        emit.getField(RTT_DEPTH)
        emit.int(test.depth)
        emit.branch(Condition.IntLess, fails)
        emit.load(LocalKind.Reference, locals.scratchRtt)
    }

    emit.getField(RTT_SUPERTYPES)
    emit.int(test.depth)
    emit.insn(Instruction.ArrayLoadReference)
    pushResource(Resource.Rtt(typeIndex))
    emit.branch(Condition.SameReference, matches)
}
