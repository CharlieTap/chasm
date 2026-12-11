package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.FunctionOutcomes
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.TrapSiteResolver
import io.github.charlietap.chasm.compiler.backend.target.UnitOutcomes
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.parallel.EarliestFailure
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.WorkCursor
import io.github.charlietap.chasm.parallel.claimEach
import io.github.charlietap.chasm.parallel.executeWorkers
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import kotlin.coroutines.cancellation.CancellationException

@InternalChasmApi
class CompileSchedule<F>(
    private val executor: ParallelTaskExecutor,
    private val ledger: ShapeLedger,
    private val backend: TargetBackend<F>,
) {

    suspend fun emit(
        plan: ModulePlan,
        trapSiteResolver: TrapSiteResolver?,
    ): Result<FunctionOutcomes<F>, CompileFailure> {

        val emitter = backend.moduleEmitter
        val signatures = emitter.signatures(plan).getOrElse { failure ->
            return Err(CompileFailure.of(failure))
        }

        val classes = plan.classes
        val entryTasks = plan.entries.tasks
        val order = classes.unitsLargestFirst()
        val results = arrayOfNulls<UnitResult<F>>(classes.units.size)
        val trapSites = arrayOfNulls<FunctionTrapSites>(if (trapSiteResolver == null) 0 else plan.types.spaces.functionCount)
        val entries = arrayOfNulls<Result<StagedCode<F>, EmissionFailure>>(entryTasks.size)
        val failures = EarliestFailure<Throwable>()
        val chunks = ChunkWork<F>(order.size)
        val entryCursor = WorkCursor(entryTasks.size)
        val workers = classes.workers

        val writers = backend.unitWriters(plan, signatures, chunks, ledger)
        executor.executeWorkers(workers) {
            val writer = writers.create()
            val builder = writer.chunkGroups
            while (true) {
                ensureActive()
                val claimed = chunks.claimUnit() ?: break
                val index = order[claimed]
                val unit = classes.units[index]
                try {
                    if (!failures.isBeyond(unit.batches.first)) {
                        val result = writer.write(unit)
                        results[index] = result
                        if (result is UnitResult.Written && trapSiteResolver != null) {
                            resolveTrapSites(plan, result.outcomes, trapSiteResolver, trapSites)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    failures.report(unit.batches.first, failure)
                } finally {
                    chunks.finishUnit()
                }
                if (builder != null) {
                    chunks.help(this, builder)
                }
            }
            claimEach(entryCursor) { task ->
                val position = classes.batches.size + task
                if (failures.isBeyond(position)) {
                    return@claimEach
                }
                try {
                    entries[task] = emitter.entries(plan, entryTasks[task])
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    failures.report(position, failure)
                }
            }
            if (builder != null) {
                chunks.helpUntilClosed(this, builder)
            }
        }

        failures.error?.let { failure -> throw failure }

        return merged(plan, results, trapSites, signatures, entries)
    }

    private fun resolveTrapSites(
        plan: ModulePlan,
        written: UnitOutcomes<F>,
        trapSiteResolver: TrapSiteResolver,
        trapSites: Array<FunctionTrapSites?>,
    ) {

        val importedFunctionCount = plan.types.spaces.importedFunctionCount
        val functions = written.unit.batches.flatMap { batch -> plan.classes.batches[batch] }
        functions.forEachIndexed { functionInUnit, function ->
            val functionIndex = function.index.index
            val definedFunction = functionIndex - importedFunctionCount
            trapSites[functionIndex] = when (val outcome = written.functions[functionInUnit]) {
                is FunctionOutcome.Emitted -> trapSiteResolver.resolve(definedFunction, outcome.methods.size > 1, outcome.sites)
                is FunctionOutcome.Rejected -> FunctionTrapSites.EMPTY
            }
        }
    }

    private fun merged(
        plan: ModulePlan,
        results: Array<UnitResult<F>?>,
        trapSites: Array<FunctionTrapSites?>,
        signatures: StagedCode<F>,
        entries: Array<Result<StagedCode<F>, EmissionFailure>?>,
    ): Result<FunctionOutcomes<F>, CompileFailure> {

        val outcomes = arrayOfNulls<FunctionOutcome>(plan.types.spaces.functionCount)
        val facts = EmissionFacts(plan.binding.fieldCount)
        val units = ArrayList<UnitOutcomes<F>>(results.size)

        for (result in results) {
            when (result) {
                is UnitResult.Written -> {
                    val written = result.outcomes
                    val functions = written.unit.batches.flatMap { batch -> plan.classes.batches[batch] }
                    functions.forEachIndexed { position, function -> outcomes[function.index.index] = written.functions[position] }
                    facts.merge(written.facts)
                    units += written
                }
                is UnitResult.TooLarge -> return Err(CompileFailure.OutputTooLarge(result.message))
                is UnitResult.Unsupported -> return Err(CompileFailure.Unsupported(result.message))
                null -> error("a unit was not written")
            }
        }

        val entryClasses = ArrayList<StagedCode<F>>(entries.size)
        for (entry in entries) {
            entryClasses += checkNotNull(entry) { "an entry task was not written" }.getOrElse { failure ->
                return Err(CompileFailure.of(failure))
            }
        }

        return Ok(FunctionOutcomes(outcomes, trapSites, facts, units, signatures, entryClasses))
    }
}
