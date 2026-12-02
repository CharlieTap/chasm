package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class FunctionCensus(
    included: BooleanArray,
) {

    private val ordinals = IntArray(included.size) { NOT_INCLUDED }

    val count: Int

    init {
        var next = 0
        for (function in included.indices) {
            if (included[function]) ordinals[function] = next++
        }
        count = next
    }

    fun ordinal(function: Int): Int {
        return ordinals[function]
    }

    companion object {
        const val NOT_INCLUDED = -1
    }
}

@InternalChasmApi
fun bridgedFunctions(
    declarations: ModuleIndexSpaces,
    summaries: List<FunctionSummary>,
): FunctionCensus {

    val bridged = BooleanArray(declarations.functionCount)
    for (summary in summaries) for (function in summary.bridged) bridged[function] = true

    return FunctionCensus(bridged)
}

@InternalChasmApi
fun referencedFunctions(
    declarations: ModuleIndexSpaces,
    summaries: List<FunctionSummary>,
): FunctionCensus {

    val referenced = BooleanArray(declarations.functionCount)
    for (summary in summaries) for (function in summary.referenced) referenced[function] = true

    return FunctionCensus(referenced)
}

@InternalChasmApi
fun Instruction.indirectCallTypeIndex(): TypeIndex? {
    return when (this) {
        is ControlInstruction.CallIndirectI -> type
        is ControlInstruction.CallIndirectS -> type
        is ControlInstruction.CallRefS -> type
        else -> null
    }
}

internal fun Instruction.isTailCall(): Boolean = this is ControlInstruction.ReturnCall ||
    this is ControlInstruction.ReturnCallIndirectI || this is ControlInstruction.ReturnCallIndirectS ||
    this is ControlInstruction.ReturnCallRefS

/** Whether [this] is a tail call by [function] to itself outside any try region, [region], which lowers to a jump. */
@InternalChasmApi
fun Instruction.isSelfTailCall(
    function: CirFunction,
    region: Int,
): Boolean = this is ControlInstruction.ReturnCall && this.function == function.index && region < 0

internal fun Instruction.isCall(): Boolean {
    return isTailCall() || this is ControlInstruction.Call ||
        this is ControlInstruction.CallIndirectI || this is ControlInstruction.CallIndirectS ||
        this is ControlInstruction.CallRefS
}

@InternalChasmApi
fun CirFunction.isLeaf(): Boolean {
    return instructions.none(Instruction::isCall)
}

internal fun Instruction.raisesException(): Boolean = this is ControlInstruction.Throw || this is ControlInstruction.ThrowRefS

internal fun collectable(
    type: ValueType,
): Boolean = type is ValueType.Reference && collectable(type.referenceType)

private fun collectable(
    type: ReferenceType,
): Boolean =
    type.heapType != AbstractHeapType.Func && type.heapType != AbstractHeapType.NoFunc
