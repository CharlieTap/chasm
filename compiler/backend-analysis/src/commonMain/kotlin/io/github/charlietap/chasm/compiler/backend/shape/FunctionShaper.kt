package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes

@InternalChasmApi
class FunctionShaper<F>(
    private val planner: FunctionPlanner,
    private val limits: MethodLimits,
    private val cutSizes: CutSizes,
    private val policy: ShapePolicy,
    private val chunkPlanner: ChunkPlanner,
    private val emitter: FunctionEmitter<F>,
    private val completion: ChunkCompletion<F>,
    private val ledger: ShapeLedger,
    private val recordsSites: Boolean,
) {

    fun shape(function: CirFunction): FunctionOutcome {

        val plan = planner.plan(function)
        val attempt = if (policy.attemptsWhole(plan)) {
            emitter.whole(plan, plan.memory)
        } else {
            WholeAttempt.Refused(Refusal.NotAttempted)
        }
        record(plan, attempt)

        return when (attempt) {
            is WholeAttempt.Rejected -> FunctionOutcome.Rejected(attempt.reason)
            is WholeAttempt.Refused -> split(plan, plan.estimate.sizes())
            is WholeAttempt.Aborted -> split(plan, cutSizes.sizes(plan, attempt.measured, attempt.position))
            is WholeAttempt.Emitted -> shaped(plan, attempt.method)
        }
    }

    private fun shaped(
        plan: FunctionPlan,
        method: EmittedMethod,
    ): FunctionOutcome {

        val sizes = method.sizes

        return when (policy.shape(plan, sizes)) {
            Shape.Whole -> {
                ledger.record(plan.function.index, ShapeEvent.KeptWhole, sizes.total)
                FunctionOutcome.Emitted(methods = listOf(method.keep()), sites = wholeSites(method), classes = emptyList(), groupFacts = emptyList())
            }
            Shape.WholeWithHelperMemory -> {
                method.discard()
                withHelpers(plan, sizes)
            }
            Shape.Split -> {
                method.discard()
                split(plan, cutSizes.sizes(plan, sizes, plan.function.instructions.size))
            }
        }
    }

    private fun withHelpers(
        plan: FunctionPlan,
        inline: MethodSizes,
    ): FunctionOutcome {

        val helper = emitter.whole(plan, MemoryMode.Helper)
        val inlineSizes = cutSizes.sizes(plan, inline, plan.function.instructions.size)

        return when (helper) {
            is WholeAttempt.Rejected -> FunctionOutcome.Rejected(helper.reason)
            is WholeAttempt.Refused -> {
                ledger.record(plan.function.index, ShapeEvent.Refused, 0)
                split(plan, inlineSizes)
            }
            is WholeAttempt.Aborted -> {
                ledger.record(plan.function.index, ShapeEvent.HelperOverLimit, helper.measured.total)
                split(plan, inlineSizes)
            }
            is WholeAttempt.Emitted -> {
                val total = helper.method.sizes.total
                if (total <= limits.method) {
                    ledger.record(plan.function.index, ShapeEvent.KeptWithHelperMemory, total)
                    FunctionOutcome.Emitted(methods = listOf(helper.method.keep()), sites = wholeSites(helper.method), classes = emptyList(), groupFacts = emptyList())
                } else {
                    helper.method.discard()
                    ledger.record(plan.function.index, ShapeEvent.HelperOverLimit, total)
                    split(plan, inlineSizes)
                }
            }
        }
    }

    private fun split(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): FunctionOutcome {

        ledger.record(plan.function.index, ShapeEvent.Split, sizes.total)

        return completion.complete(plan, chunkPlanner.plan(plan, sizes), emitter)
    }

    private fun wholeSites(method: EmittedMethod): List<MethodSites> {
        return if (recordsSites) {
            listOf(method.sites)
        } else {
            emptyList()
        }
    }

    private fun record(
        plan: FunctionPlan,
        attempt: WholeAttempt,
    ) {

        val function = plan.function.index
        when (attempt) {
            is WholeAttempt.Refused -> {
                val event = if (attempt.reason == Refusal.NotAttempted) ShapeEvent.Skipped else ShapeEvent.Refused
                ledger.record(function, event, 0)
            }
            is WholeAttempt.Aborted -> ledger.record(function, ShapeEvent.AbortedAtGuard, attempt.measured.total)
            is WholeAttempt.Emitted -> {
                val total = attempt.method.sizes.total
                if (total > limits.method) {
                    ledger.record(function, ShapeEvent.CompletedOverLimit, total)
                }
            }
            is WholeAttempt.Rejected -> Unit
        }
    }
}

@InternalChasmApi
interface CutSizes {

    fun sizes(
        plan: FunctionPlan,
        measured: MethodSizes,
        measuredPositions: Int,
    ): MethodSizes
}

@InternalChasmApi
class MeasuredCutSizes : CutSizes {

    override fun sizes(
        plan: FunctionPlan,
        measured: MethodSizes,
        measuredPositions: Int,
    ): MethodSizes {
        return plan.estimate.sizes().after(measured, measuredPositions)
    }
}
