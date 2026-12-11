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
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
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
    private val preparation: ModulePreparation<F>,
    private val linkPlanner: LinkPlanner,
    private val schedule: CompileSchedule<F>,
    private val emitter: ModuleEmitter<F>,
    private val executor: ParallelTaskExecutor,
    private val trapSourceLocator: TrapSourceLocator,
) {

    suspend fun compile(
        input: ModuleInput,
        runtime: RuntimeConfig,
    ): Result<CompiledArtifact, CompileFailure> {

        val locations = if (runtime.stacktraces) SourceLocationRecording.INSTRUCTION_OFFSETS else SourceLocationRecording.NONE
        val source = sources.read(input, runtime.limits.memory, locations).getOrElse { failure ->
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
        ).getOrElse { failure ->
            return Err(failure)
        }
        currentCoroutineContext().ensureActive()

        val trapSiteSource = if (runtime.stacktraces) TrapSiteSource(module, prepared.code, source.locations, trapSourceLocator) else null
        val plan = linkPlanner.link(prepared.types, prepared.code, prepared.summaries)
        val outcomes = schedule.emit(plan, trapSiteSource).getOrElse { failure ->
            return Err(failure)
        }
        currentCoroutineContext().ensureActive()

        val rejected = outcomes.rejected()
        if (rejected.isNotEmpty()) {
            return Err(CompileFailure.Functions(rejected))
        }

        val sealed = emitter.seal(plan, prepared.typeClasses, outcomes, SourceFacts(module), executor).getOrElse { failure ->
            return Err(CompileFailure.of(failure))
        }
        currentCoroutineContext().ensureActive()

        return Ok(CompiledArtifact(sealed, declarations, source.hash))
    }
}
