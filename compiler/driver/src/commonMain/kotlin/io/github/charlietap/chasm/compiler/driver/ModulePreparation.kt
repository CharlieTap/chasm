package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.fold
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummary
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlanner
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.frontend.CompilationError
import io.github.charlietap.chasm.compiler.frontend.FrontendWorkspace
import io.github.charlietap.chasm.compiler.frontend.FunctionFrontend
import io.github.charlietap.chasm.compiler.frontend.frontendBatches
import io.github.charlietap.chasm.compiler.frontend.functionFrontend
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.WorkCursor
import io.github.charlietap.chasm.parallel.claimEach
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@InternalChasmApi
class PreparedModule<out F>(
    val types: TypePlan,
    val typeClasses: StagedCode<F>,
    val code: CirModule,
    val summaries: List<FunctionSummary>,
    val bodyOffsets: List<IntArray?>?,
)

@InternalChasmApi
class ModulePreparation<F>(
    private val executor: ParallelTaskExecutor,
    private val typePlanner: TypePlanner,
    private val emitter: ModuleEmitter<F>,
    private val trapSites: TrapSiteSource,
) {

    suspend fun prepare(
        source: SourceModule,
        spaces: ModuleIndexSpaces,
        referenceTests: ReferenceTests,
        declarations: ModuleDeclarations,
        policy: FrontendPolicy,
        collectsTrapSites: Boolean,
    ): Result<PreparedModule<F>, CompileFailure> {

        val module = source.module
        val batches = frontendBatches(module)
        val frontend = functionFrontend(module, module.typeResolver(), executor, batches, policy.devirtualiseIndirectCalls, policy.recordProvenance)
        val preparation = Preparation(module.functions.size)
        val moduleTasks = ModuleTasks(source, spaces, referenceTests, declarations, typePlanner, emitter, trapSites.takeIf { collectsTrapSites })

        val parallel = batches.batches
        if (parallel == null) {
            ModuleTask.entries.forEach(moduleTasks::run)
            val workspace = FrontendWorkspace()
            val summarizer = FunctionSummarizer(spaces, referenceTests)
            val context = currentCoroutineContext()
            for (function in module.functions.indices) {
                context.ensureActive()
                preparation.prepare(function, frontend, workspace, summarizer)
            }
        } else {
            val tasks = ModuleTask.entries
            val cursor = WorkCursor(tasks.size + parallel.count)
            executor.executeCancellableWorkers(batches.workers) {
                val workspace = FrontendWorkspace()
                val summarizer = FunctionSummarizer(spaces, referenceTests)
                claimEach(cursor) { task ->
                    if (task < tasks.size) {
                        moduleTasks.run(tasks[task])
                    } else {
                        val batch = task - tasks.size
                        for (function in parallel.start(batch) until parallel.end(batch)) {
                            preparation.prepare(function, frontend, workspace, summarizer)
                        }
                    }
                }
            }
        }

        val failures = LinkedHashMap<Int, CompilationError>()
        preparation.failures.forEachIndexed { function, failure ->
            if (failure != null) {
                failures[module.functions[function].idx.idx.toInt()] = failure
            }
        }
        if (failures.isNotEmpty()) {
            return Err(CompileFailure.Frontend(failures))
        }

        val typeClasses = moduleTasks.typeClasses().getOrElse { failure ->
            return Err(CompileFailure.of(failure))
        }

        return Ok(
            PreparedModule(
                types = moduleTasks.types(),
                typeClasses = typeClasses,
                code = CirModule(functions = preparation.compiled.map { function -> checkNotNull(function) }),
                summaries = preparation.summaries.map { summary -> checkNotNull(summary) },
                bodyOffsets = moduleTasks.bodyOffsets(),
            ),
        )
    }
}

private enum class ModuleTask {
    TYPES,
    BODY_OFFSETS,
    SOURCE_HASH,
}

private class ModuleTasks<F>(
    private val source: SourceModule,
    private val spaces: ModuleIndexSpaces,
    private val referenceTests: ReferenceTests,
    private val declarations: ModuleDeclarations,
    private val typePlanner: TypePlanner,
    private val emitter: ModuleEmitter<F>,
    private val trapSites: TrapSiteSource?,
) {

    private var types: TypePlan? = null

    private var typeClasses: Result<StagedCode<F>, EmissionFailure>? = null

    private var bodyOffsets: List<IntArray?>? = null

    fun run(task: ModuleTask) {
        when (task) {
            ModuleTask.TYPES -> {
                val planned = typePlanner.plan(source.module, declarations, spaces, referenceTests)
                types = planned
                typeClasses = emitter.typeClasses(source.module, planned)
            }
            ModuleTask.BODY_OFFSETS -> {
                bodyOffsets = trapSites?.bodyOffsets(source)
            }
            ModuleTask.SOURCE_HASH -> {
                source.hash
            }
        }
    }

    fun types(): TypePlan {
        return checkNotNull(types) { "the type plan was not built" }
    }

    fun typeClasses(): Result<StagedCode<F>, EmissionFailure> {
        return checkNotNull(typeClasses) { "the type classes were not built" }
    }

    fun bodyOffsets(): List<IntArray?>? {
        return bodyOffsets
    }
}

private class Preparation(
    functions: Int,
) {

    val compiled = arrayOfNulls<CirFunction>(functions)

    val summaries = arrayOfNulls<FunctionSummary>(functions)

    val failures = arrayOfNulls<CompilationError>(functions)

    fun prepare(
        function: Int,
        frontend: FunctionFrontend,
        workspace: FrontendWorkspace,
        summarizer: FunctionSummarizer,
    ) {
        frontend.compile(function, workspace).fold(
            success = { compiledFunction ->
                compiled[function] = compiledFunction
                summaries[function] = summarizer.summarize(compiledFunction)
            },
            failure = { failure -> failures[function] = failure },
        )
    }
}
