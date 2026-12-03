package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.jvm.binding.ClassConstants
import io.github.charlietap.chasm.compiler.backend.jvm.binding.LongsField
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.UnitOutcomes
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.klaas.KlaasClassFullException

internal class ClassUnitWriters(
    private val context: ClassModuleContext,
    private val helpers: ChunkHelpers<Nothing>,
    private val ledger: ShapeLedger,
) : UnitWriters<Nothing> {

    override fun create(): UnitWriter<Nothing> {

        val worker = ClassWorkerState(context)
        val chunkGroups = if (helpers.buildsOnOtherWorkers) ClassChunkGroupBuilder(worker) else null

        return ClassUnitWriter(worker, ShapingFunctionLowerer(helpers, ledger), chunkGroups)
    }
}

internal class ClassUnitWriter(
    private val worker: ClassWorkerState,
    private val functionLowerer: FunctionLowerer,
    override val chunkGroups: ChunkGroupBuilder<Nothing>?,
) : UnitWriter<Nothing> {

    private val context = worker.context

    private val planner = context.functionPlanner(FunctionWorkspace())

    override fun write(unit: CodeUnit): UnitResult<Nothing> {

        val facts = EmissionFacts(context.plan.binding.fieldCount)
        val outcomes = ArrayList<FunctionOutcome>()
        val classes = ArrayList<StagedClass>()

        return try {
            for (batch in unit.batches) {
                lowerBatch(batch, facts, outcomes, classes)
            }
            UnitResult.Written(UnitOutcomes(unit, outcomes, facts, StagedCode(generated = classes.map(StagedClass::internalName), classes = classes)))
        } catch (full: KlaasClassFullException) {
            UnitResult.TooLarge(unit, classFullMessage(checkNotNull(worker.openOwner), full))
        } finally {
            worker.abortOpen()
        }
    }

    private fun lowerBatch(
        batch: Int,
        facts: EmissionFacts,
        outcomes: MutableList<FunctionOutcome>,
        classes: MutableList<StagedClass>,
    ) {

        val owner = context.names.code(batch)
        val klass = worker.beginMethodsClass(owner)
        val longsFields = LinkedHashMap<String, LongsField>()

        for (function in context.batches[batch]) {
            when (val result = functionLowerer.lower(context, worker, klass, planner, function, context.functionMethod(function.index))) {
                is FunctionResult.Rejected -> outcomes += FunctionOutcome.Rejected(result.reason)
                is FunctionResult.Lowered -> {
                    outcomes += result.outcome
                    result.outcome.groupFacts.forEach(facts::merge)
                    result.staged.forEach { code -> classes += code.classes }
                    for (generated in result.methods) {
                        generated.boundFields.forEach(facts::use)
                        if (generated.code !is MethodCode.Detached) {
                            generated.longsFields.forEach { field -> longsFields.putIfAbsent(field.name, field) }
                        }
                    }
                    classes += result.ownedClasses
                }
            }
        }

        ClassConstants(owner, longsFields.values.toList()).declare(klass, worker.symbols)
        classes += StagedClass(internalName(owner), worker.finishMethodsClass())
    }
}

private class ClassChunkGroupBuilder(
    private val worker: ClassWorkerState,
) : ChunkGroupBuilder<Nothing> {

    override fun build(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<Nothing> {

        val context = worker.context
        val method = context.functionMethod(plan.function.index)
        val emission = FunctionEmission(worker, plan, method, context.profile.limits, DetachedGroupClasses.StagedPerGroup)

        return try {
            emission.chunks(chunks, group)
        } catch (full: KlaasClassFullException) {
            ChunkResult.Rejected(classFullMessage(group.owner, full))
        } finally {
            worker.abortChunks()
        }
    }
}

internal fun classFullMessage(
    owner: String,
    full: KlaasClassFullException,
): String {
    return "generated class ${internalName(owner)} does not fit in one JVM class: ${full.message}"
}
