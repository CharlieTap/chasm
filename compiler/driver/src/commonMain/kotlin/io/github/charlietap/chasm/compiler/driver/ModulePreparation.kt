package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.fold
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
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
import io.github.charlietap.chasm.parallel.executeWorkers
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@InternalChasmApi
class PreparedModule<out F>(
    val types: TypePlan,
    val typeClasses: StagedCode<F>,
    val code: CirModule,
    val summaries: List<FunctionSummary>,
    val trapSites: Map<Int, FunctionTrapSites>,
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
    ): Result<PreparedModule<F>, CompileFailure> {

        val module = source.module
        val batches = frontendBatches(module, executor.parallelism)
        val frontend = functionFrontend(module, module.typeResolver(), executor, batches, policy.devirtualiseIndirectCalls, policy.recordProvenance)
        val preparation = Preparation(module, source.locations, trapSites)
        val moduleTasks = ModuleTasks(source, spaces, referenceTests, declarations, typePlanner, emitter)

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
            executor.executeWorkers(batches.workers) {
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
                trapSites = preparation.trapSites(),
            ),
        )
    }
}

private enum class ModuleTask {
    TYPES,
    SOURCE_HASH,
}

private class ModuleTasks<F>(
    private val source: SourceModule,
    private val spaces: ModuleIndexSpaces,
    private val referenceTests: ReferenceTests,
    private val declarations: ModuleDeclarations,
    private val typePlanner: TypePlanner,
    private val emitter: ModuleEmitter<F>,
) {

    private var types: TypePlan? = null

    private var typeClasses: Result<StagedCode<F>, EmissionFailure>? = null

    fun run(task: ModuleTask) {
        when (task) {
            ModuleTask.TYPES -> {
                val planned = typePlanner.plan(source.module, declarations, spaces, referenceTests)
                types = planned
                typeClasses = emitter.typeClasses(source.module, planned)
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
}

private class Preparation(
    private val module: Module,
    private val locations: SourceLocations,
    private val trapSites: TrapSiteSource,
) {

    val compiled = arrayOfNulls<CirFunction>(module.functions.size)

    val summaries = arrayOfNulls<FunctionSummary>(module.functions.size)

    val failures = arrayOfNulls<CompilationError>(module.functions.size)

    private val sites = arrayOfNulls<FunctionTrapSites>(if (locations is SourceLocations.Recorded) module.functions.size else 0)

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
                if (locations is SourceLocations.Recorded) {
                    sites[function] = trapSites.sites(module.functions[function], compiledFunction, locations.instructionOffsets[function])
                }
            },
            failure = { failure -> failures[function] = failure },
        )
    }

    fun trapSites(): Map<Int, FunctionTrapSites> {

        val byFunction = HashMap<Int, FunctionTrapSites>()
        sites.forEachIndexed { function, functionSites ->
            if (functionSites != null) {
                byFunction[checkNotNull(compiled[function]).index.index] = functionSites
            }
        }

        return byFunction
    }
}
