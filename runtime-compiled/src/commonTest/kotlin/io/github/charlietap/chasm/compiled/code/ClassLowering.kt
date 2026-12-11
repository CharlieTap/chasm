package io.github.charlietap.chasm.compiled.code

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.jvm.ClassBackend
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.driver.CompileSchedule
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.driver.TrapSiteSource
import io.github.charlietap.chasm.compiler.driver.compileExecutor
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import kotlinx.coroutines.runBlocking

internal fun lowerClasses(
    module: Module,
    code: CirModule,
    options: JvmOptions,
    locations: SourceLocations = SourceLocations.Unrecorded,
): SealedModule = runBlocking {

    val backend = ClassBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = backend.typePlanner().plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
    val plan = backend.linkPlanner(compileExecutor.parallelism).link(types, code, summaries)
    val typeClasses = backend.moduleEmitter.typeClasses(module, types).getOrElse { failure -> throw GenerationFailed(emissionFailure(failure)) }
    val trapSites = if (options.stacktraces) TrapSiteSource(module, code, locations, TrapSourceLocator()) else null
    val outcomes = CompileSchedule(compileExecutor, SilentShapeLedger(), backend).emit(plan, trapSites).getOrElse { failure ->
        throw GenerationFailed(failure)
    }
    val rejected = outcomes.rejected()
    if (rejected.isNotEmpty()) {
        throw GenerationFailed(CompileFailure.Functions(rejected))
    }

    backend.moduleEmitter.seal(plan, typeClasses, outcomes, SourceFacts(module), compileExecutor).getOrElse { failure ->
        throw GenerationFailed(emissionFailure(failure))
    }
}

internal class GenerationFailed(
    val failure: CompileFailure,
) : IllegalStateException(
        when (failure) {
            is CompileFailure.Functions -> "cannot generate functions: " + failure.reasons.entries.joinToString { (index, reason) -> "$index ($reason)" }
            is CompileFailure.OutputTooLarge -> failure.message
            is CompileFailure.Unsupported -> failure.message
            else -> failure.toString()
        },
    )

private fun emissionFailure(failure: EmissionFailure): CompileFailure {
    return when (failure) {
        is EmissionFailure.TooLarge -> CompileFailure.OutputTooLarge(failure.message)
        is EmissionFailure.Unsupported -> CompileFailure.Unsupported(failure.message)
    }
}
