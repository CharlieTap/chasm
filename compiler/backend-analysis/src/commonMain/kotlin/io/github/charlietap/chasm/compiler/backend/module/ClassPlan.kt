package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.functionBatches
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.parallel.selectWorkerCount
import io.github.charlietap.chasm.type.FunctionType

@InternalChasmApi
class CodeUnit(
    val batches: IntRange,
    val work: Long,
    val file: Int,
)

@InternalChasmApi
class ClassPlan internal constructor(
    val names: GeneratedClassNames,
    val batches: List<List<CirFunction>>,
    val files: List<IntRange>,
    val units: List<CodeUnit>,
    val workers: Int,
    private val methods: Array<MethodRef?>,
    private val batchOf: IntArray,
) {

    fun method(function: FunctionIndex): MethodRef {
        return checkNotNull(methods[function.index]) { "function ${function.index} has no method" }
    }

    fun codeClass(function: FunctionIndex): String {
        return names.code(batchOf[function.index])
    }

    fun batchWork(batch: Int): Long {
        return batches[batch].sumOf { function -> function.instructions.size + FUNCTION_WORK }.toLong()
    }

    fun unitsLargestFirst(): IntArray {
        return units.indices.sortedByDescending { unit -> units[unit].work }.toIntArray()
    }

    companion object {
        const val FUNCTION_WORK = 64
    }
}

@InternalChasmApi
fun interface FunctionMethods {
    fun method(
        owner: String,
        function: Int,
        type: FunctionType,
    ): MethodRef
}

@InternalChasmApi
fun interface FilePartition {
    fun files(work: LongArray): List<IntRange>
}

@InternalChasmApi
class ClassPlanner(
    private val names: GeneratedClassNames,
    private val batchInstructions: Int,
    private val batchFunctions: Int,
    private val chunkGroupInstructions: Int,
    private val helpedGroups: Boolean,
    private val parallelism: ParallelismPolicy,
    private val processors: Int = availableParallelProcessors(),
    private val methods: FunctionMethods,
    private val partition: FilePartition,
) {

    fun plan(
        code: CirModule,
        spaces: ModuleIndexSpaces,
        entryTasks: Int,
    ): ClassPlan {

        val batches = functionBatches(code.functions, batchInstructions, batchFunctions)
        val batchOf = IntArray(spaces.functionCount) { NO_BATCH }
        val methodRefs = arrayOfNulls<MethodRef>(spaces.functionCount)
        batches.forEachIndexed { batch, functions ->
            functions.forEach { function ->
                batchOf[function.index.index] = batch
                methodRefs[function.index.index] = methods.method(names.code(batch), function.index.index, spaces.functionType(function.type))
            }
        }

        val batchWork = LongArray(batches.size) { batch -> batches[batch].sumOf { function -> function.instructions.size + ClassPlan.FUNCTION_WORK }.toLong() }
        val files = partition.files(batchWork)
        val groups = if (helpedGroups) batches.sumOf { functions -> functions.sumOf(::helpedGroupCount) } else 0
        val largestBatch = batches.indices.maxOfOrNull { batch -> ownerWork(batches[batch], batchWork[batch]) } ?: 0L
        val selected = selectWorkerCount(batchWork.sum(), largestBatch, batches.size + groups + entryTasks, parallelism, processors)
        val unitsPerFile = if (files.isEmpty() || selected < files.size * FILE_CUT_MULTIPLE) 1 else (selected + files.size - 1) / files.size
        val units = ArrayList<CodeUnit>()
        files.forEachIndexed { file, range -> units += unitsOf(file, range, batchWork, unitsPerFile) }

        return ClassPlan(
            names = names,
            batches = batches,
            files = files,
            units = units,
            workers = maxOf(1, minOf(selected, units.size + groups + entryTasks)),
            methods = methodRefs,
            batchOf = batchOf,
        )
    }

    private fun helpedGroupCount(function: CirFunction): Int {
        val instructions = function.instructions.size
        return if (instructions > chunkGroupInstructions) (instructions + chunkGroupInstructions - 1) / chunkGroupInstructions else 0
    }

    private fun ownerWork(
        functions: List<CirFunction>,
        work: Long,
    ): Long {

        if (!helpedGroups) {
            return work
        }

        return functions.sumOf { function -> minOf(function.instructions.size, chunkGroupInstructions).toLong() + ClassPlan.FUNCTION_WORK }
    }

    private fun unitsOf(
        file: Int,
        range: IntRange,
        batchWork: LongArray,
        unitsPerFile: Int,
    ): List<CodeUnit> {

        if (range.isEmpty()) {
            return emptyList()
        }

        val count = minOf(unitsPerFile, range.count())
        val fileWork = range.sumOf { batch -> batchWork[batch] }
        val units = ArrayList<CodeUnit>(count)
        var start = range.first
        var work = 0L
        var cumulative = 0L
        for (batch in range) {
            work += batchWork[batch]
            cumulative += batchWork[batch]
            val remainingUnits = count - units.size - 1
            val remainingBatches = range.last - batch
            val boundary = fileWork * (units.size + 1) / count
            if (remainingUnits > 0 && remainingBatches >= remainingUnits && (cumulative >= boundary || remainingBatches == remainingUnits)) {
                units += CodeUnit(start..batch, work, file)
                start = batch + 1
                work = 0L
            }
        }
        units += CodeUnit(start..range.last, work, file)

        return units
    }

    private companion object {
        const val NO_BATCH = -1
        const val FILE_CUT_MULTIPLE = 2
    }
}
