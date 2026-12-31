package io.github.charlietap.chasm.compiler.frontend

import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.compiler.frontend.context.FunctionCompilationContext
import io.github.charlietap.chasm.compiler.frontend.context.function
import io.github.charlietap.chasm.compiler.frontend.context.global
import io.github.charlietap.chasm.compiler.frontend.context.globalType
import io.github.charlietap.chasm.compiler.frontend.instruction.emitGlobalGet
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefAsNonNull
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefCast
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefEq
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefFunc
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefIsNull
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefNull
import io.github.charlietap.chasm.compiler.frontend.instruction.emitRefTest
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal fun compileGlobalGetInstruction(
    state: FunctionCompilationContext,
    instruction: VariableInstruction.GlobalGet,
) {
    val global = state.compiler.global(instruction.globalIdx)
    val destination = destination(state, null)
    state.emitGlobalGet(global, destination.slot)
    completeDestination(state, state.compiler.globalType(instruction.globalIdx), destination)
}

internal fun compileReferenceInstruction(
    state: FunctionCompilationContext,
    instruction: ReferenceInstruction,
) {
    val i32Type = TypeWord.I32
    val destination: Destination
    val resultType: TypeWord

    when (instruction) {
        is ReferenceInstruction.RefNull -> {
            resultType = instruction.type
            destination = destination(state, null)
            state.emitRefNull(destination.slot)
        }
        is ReferenceInstruction.RefFunc -> {
            resultType = TypeWord.concrete(state.compiler.functionTypes[instruction.funcIdx.toInt()], nullable = false)
            destination = destination(state, null)
            state.emitRefFunc(state.compiler.function(instruction.funcIdx), destination.slot)
        }
        is ReferenceInstruction.RefIsNull -> {
            val operand = state.pop()
            resultType = i32Type
            destination = destination(state, operand)
            state.emitRefIsNull(state.materialize(operand), destination.slot)
        }
        is ReferenceInstruction.RefAsNonNull -> {
            val operand = state.pop()
            resultType = operand.type.nonNull()
            destination = destination(state, operand)
            state.emitRefAsNonNull(state.materialize(operand), destination.slot)
        }
        is ReferenceInstruction.RefEq -> {
            val second = state.pop()
            val first = state.pop()
            resultType = i32Type
            val mayBeI31 = mayHoldI31(first.type) && mayHoldI31(second.type)
            destination = destination(state, first)
            state.emitRefEq(state.materialize(first), state.materialize(second), destination.slot, mayBeI31)
        }
        is ReferenceInstruction.RefTest -> {
            val operand = state.pop()
            resultType = i32Type
            destination = destination(state, operand)
            state.emitRefTest(
                state.materialize(operand),
                destination.slot,
                instruction.referenceType,
            )
        }
        is ReferenceInstruction.RefCast -> {
            val operand = state.pop()
            resultType = instruction.referenceType
            destination = destination(state, operand)
            state.emitRefCast(
                state.materialize(operand),
                destination.slot,
                instruction.referenceType,
            )
        }
    }

    completeDestination(state, resultType, destination)
}

private fun mayHoldI31(type: TypeWord): Boolean {
    return when {
        !type.isReference -> true
        type.isConcrete -> false
        else -> type.code == TypeCode.I31 || type.code == TypeCode.EQ || type.code == TypeCode.ANY
    }
}
