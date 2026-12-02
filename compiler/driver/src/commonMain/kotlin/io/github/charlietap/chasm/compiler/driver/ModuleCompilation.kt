package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.module.LinkPlanner
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.file.Path

@InternalChasmApi
sealed interface ModuleInput {

    class Bytes(
        val bytes: ByteArray,
    ) : ModuleInput

    class File(
        val path: Path,
    ) : ModuleInput
}

@InternalChasmApi
class CompiledArtifact(
    val module: SealedModule,
    val declarations: ModuleDeclarations,
    val sourceHash: String,
)

@InternalChasmApi
class ModuleCompilation<F>(
    private val sources: ModuleSources,
    private val trapSites: TrapSiteSource,
    private val preparation: ModulePreparation<F>,
    private val linkPlanner: LinkPlanner,
    private val schedule: CompileSchedule<F>,
    private val emitter: ModuleEmitter<F>,
    private val executor: ParallelTaskExecutor,
) {

    suspend fun compile(
        input: ModuleInput,
        runtime: RuntimeConfig,
    ): Result<CompiledArtifact, CompileFailure> {

        val source = read(input, runtime).getOrElse { failure ->
            return Err(CompileFailure.Source(failure))
        }
        currentCoroutineContext().ensureActive()

        val module = source.module
        val spaces = ModuleIndexSpaces(module)
        val referenceTests = ReferenceTests(module.definedTypes)
        val declarations = ModuleDeclarationsFactory(module)
        val prepared = preparation.prepare(
            source = source,
            spaces = spaces,
            referenceTests = referenceTests,
            declarations = declarations,
            policy = FrontendPolicy.of(runtime),
            collectsTrapSites = runtime.stacktraces,
        ).getOrElse { failure ->
            return Err(failure)
        }
        currentCoroutineContext().ensureActive()

        val plan = linkPlanner.link(prepared.types, prepared.code, prepared.summaries)
        val outcomes = schedule.emit(plan).getOrElse { failure ->
            return Err(failure)
        }
        currentCoroutineContext().ensureActive()

        val rejected = outcomes.rejected()
        if (rejected.isNotEmpty()) {
            return Err(CompileFailure.Functions(rejected))
        }

        val sites = prepared.bodyOffsets?.let { offsets -> trapSites.sites(module, prepared.code, offsets) }.orEmpty()
        val sealed = emitter.seal(plan, prepared.typeClasses, outcomes, SourceFacts(module, sites), executor).getOrElse { failure ->
            return Err(CompileFailure.of(failure))
        }
        currentCoroutineContext().ensureActive()

        return Ok(CompiledArtifact(sealed, declarations, source.hash))
    }

    private fun read(
        input: ModuleInput,
        runtime: RuntimeConfig,
    ): Result<SourceModule, SourceFailure> {
        return when (input) {
            is ModuleInput.Bytes -> sources.read(input.bytes, runtime.limits.memory)
            is ModuleInput.File -> sources.read(input.path, runtime.stacktraces, runtime.limits.memory)
        }
    }
}
