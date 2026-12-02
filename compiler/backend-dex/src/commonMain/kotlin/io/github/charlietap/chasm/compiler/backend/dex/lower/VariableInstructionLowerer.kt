package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.cir.GlobalIndex
import io.github.charlietap.chasm.cir.VariableInstruction
import io.github.charlietap.chasm.compiler.backend.abi.GLOBAL_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_GLOBAL_VALUE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.type.ValueType

internal fun lowerVariableInstruction(
    instruction: VariableInstruction,
    context: LowerContext,
) {
    if (context.holdsReference(instruction)) {
        return context.lowerReferenceGlobal(instruction)
    }
    when (instruction) {
        is VariableInstruction.GlobalGetS -> {
            context.loadGlobal(instruction.global)
            context.emit.getField(Registers.W0, Registers.OBJECT, GLOBAL_VALUE)
            context.store(instruction.destinationSlot, Registers.W0)
        }
        is VariableInstruction.GlobalSetI -> {
            context.loadGlobal(instruction.global)
            context.emit.constWide(Registers.W0, instruction.value)
            context.emit.putField(Registers.W0, Registers.OBJECT, GLOBAL_VALUE)
        }
        is VariableInstruction.GlobalSetS -> {
            context.loadGlobal(instruction.global)
            context.loadWide(Registers.W0, instruction.sourceSlot)
            context.emit.putField(Registers.W0, Registers.OBJECT, GLOBAL_VALUE)
        }
    }
}

private fun LowerContext.holdsReference(instruction: VariableInstruction): Boolean {
    val global = when (instruction) {
        is VariableInstruction.GlobalGetS -> instruction.global
        is VariableInstruction.GlobalSetI -> instruction.global
        is VariableInstruction.GlobalSetS -> instruction.global
    }
    return declarations.globalType(global) is ValueType.Reference
}

private fun LowerContext.lowerReferenceGlobal(instruction: VariableInstruction) {
    when (instruction) {
        is VariableInstruction.GlobalGetS -> {
            loadReferenceGlobal(instruction.global)
            emit.getField(Registers.SECOND_OBJECT, Registers.OBJECT, REFERENCE_GLOBAL_VALUE)
            storeReference(instruction.destinationSlot, Registers.SECOND_OBJECT)
        }
        is VariableInstruction.GlobalSetI -> {
            loadReferenceGlobal(instruction.global)
            emit.const(Registers.SECOND_OBJECT, 0)
            emit.putField(Registers.SECOND_OBJECT, Registers.OBJECT, REFERENCE_GLOBAL_VALUE)
        }
        is VariableInstruction.GlobalSetS -> {
            loadReferenceGlobal(instruction.global)
            loadReference(Registers.SECOND_OBJECT, instruction.sourceSlot)
            emit.putField(Registers.SECOND_OBJECT, Registers.OBJECT, REFERENCE_GLOBAL_VALUE)
        }
    }
}

private fun LowerContext.loadGlobal(
    global: GlobalIndex,
) = loadObject(Registers.OBJECT, Resource.Global(global.index))

private fun LowerContext.loadReferenceGlobal(
    global: GlobalIndex,
) {
    loadObject(Registers.OBJECT, Resource.ReferenceGlobal(global.index))
}
