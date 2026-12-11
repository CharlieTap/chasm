package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.FunctionShaper
import io.github.charlietap.chasm.compiler.backend.shape.MeasuredCutSizes
import io.github.charlietap.chasm.compiler.backend.shape.OwnerChunkCompletion
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexFragment

internal fun interface FunctionLowerer {
    fun lower(
        worker: DexWorkerState,
        function: CirFunction,
        file: DexFile,
        code: ClassBuilder,
    ): FunctionOutcome
}

internal class ShapingFunctionLowerer(
    private val helpers: ChunkHelpers<DexFragment>,
    private val ledger: ShapeLedger,
) : FunctionLowerer {

    private var shaping: WorkerShaping? = null

    override fun lower(
        worker: DexWorkerState,
        function: CirFunction,
        file: DexFile,
        code: ClassBuilder,
    ): FunctionOutcome {

        val shaping = shaping ?: WorkerShaping(worker, BatchOutput(file, code), helpers, ledger).also { created -> shaping = created }
        check(shaping.worker === worker) { "a function lowerer serves one worker" }
        shaping.output.file = file
        shaping.output.code = code

        return shaping.shaper.shape(function)
    }
}

private class WorkerShaping(
    val worker: DexWorkerState,
    val output: BatchOutput,
    helpers: ChunkHelpers<DexFragment>,
    ledger: ShapeLedger,
) {

    private val limits = worker.profile.limits

    private val forced = worker.options.splitInstructions

    private val chunkPlanner = ChunkPlanner(limits, DexChunkNames(worker), ChunkFramePlanner(limits, worker.summarizer), forced)

    val shaper = FunctionShaper(
        planner = worker.functionPlanner,
        limits = limits,
        cutSizes = MeasuredCutSizes(),
        policy = DexShapePolicy(limits, forcedSplit = forced != null),
        chunkPlanner = chunkPlanner,
        emitter = DexFunctionEmitter(worker, limits, output, RegisterHomesAssigner(), DexChunkEmitters(worker, limits)),
        completion = OwnerChunkCompletion(chunkPlanner, helpers, ledger),
        ledger = ledger,
        recordsSites = worker.options.stacktraces,
    )
}

internal class BatchOutput(
    var file: DexFile,
    var code: ClassBuilder,
)
