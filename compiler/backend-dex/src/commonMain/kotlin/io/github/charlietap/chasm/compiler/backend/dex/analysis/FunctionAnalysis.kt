package io.github.charlietap.chasm.compiler.backend.dex.analysis

import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.MemoryIndex
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.form.arrayCopy
import io.github.charlietap.chasm.compiler.backend.analysis.key
import io.github.charlietap.chasm.compiler.backend.dex.DexWorkerState
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode

internal class FunctionAnalysis(
    val facts: FunctionFacts,
    val memoryMode: MemoryMode,
    val cachedConstants: List<Resource>,
) {
    val usesInlineMemory = memoryMode != MemoryMode.Helper

    val unsafeMemory = memoryMode == MemoryMode.Unsafe

    private val cachedConstantIndex: Map<Resource, Int>? = if (cachedConstants.size > LINEAR_LOOKUP_LIMIT) {
        cachedConstants.withIndex().associate { (index, resource) -> resource to index }
    } else {
        null
    }

    fun cachedConstantSlot(resource: Resource): Int? {

        val index = cachedConstantIndex
        if (index == null) {
            val slot = cachedConstants.indexOf(resource)
            return if (slot >= 0) slot else null
        }

        return index[resource]
    }

    private companion object {
        const val LINEAR_LOOKUP_LIMIT = 4
    }
}

internal fun analyzeFunction(
    worker: DexWorkerState,
    function: CirFunction,
    facts: FunctionFacts,
    memoryMode: MemoryMode,
): FunctionAnalysis {

    val usesInlineMemory = memoryMode != MemoryMode.Helper

    return FunctionAnalysis(
        facts = facts,
        memoryMode = memoryMode,
        cachedConstants = cachedConstants(worker, function, facts.plan.table, worker.inlineMemory.takeIf { usesInlineMemory }),
    )
}

private fun cachedConstants(
    worker: DexWorkerState,
    function: CirFunction,
    table: InstructionTable,
    inlineMemory: MemoryIndex?,
): List<Resource> {

    val census = worker.plan.summary(function).resources
    val inlineKey = inlineMemory?.let { memory -> Resource.Memory(memory.index).key() }
    val constants = ArrayList<Resource>()
    for (index in census.keys.indices) {
        val key = census.key(index)
        if (key != inlineKey && census.counts[index] >= CACHE_THRESHOLD) {
            constants += key.resource()
        }
    }

    if (inlineMemory != null && function.reloadsMemory(worker, table)) {
        constants += Resource.Memory(inlineMemory.index)
    }

    return constants
}

private fun CirFunction.reloadsMemory(
    worker: DexWorkerState,
    table: InstructionTable,
): Boolean {
    return exceptions != null || instructions.indices.any { position ->
        when (val instruction = instructions[position]) {
            is ControlInstruction.Call ->
                worker.declarations.isImported(instruction.function) || worker.effects.mayGrowMemory[instruction.function.index]
            is ControlInstruction.CallIndirectI, is ControlInstruction.CallIndirectS, is ControlInstruction.CallRefS -> true
            is MemoryInstruction -> table.accesses.accessIndexAt(position) < 0
            else -> false
        }
    }
}

private const val CACHE_THRESHOLD = 2

internal fun Instruction.isArrayCopy() = (this as? AggregateInstruction)?.arrayCopy() != null
