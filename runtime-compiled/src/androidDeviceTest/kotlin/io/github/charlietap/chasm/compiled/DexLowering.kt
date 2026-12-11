package io.github.charlietap.chasm.compiled

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.dex.DexBackend
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.compiler.driver.CompileSchedule
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.driver.TrapSiteSource
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import kotlinx.coroutines.runBlocking
import io.github.charlietap.chasm.ast.module.Module as WasmModule

internal class LoweredDex(
    val dex: List<ByteArray>,
    val resources: Map<String, ByteArray>,
)

internal fun lowerDex(
    module: WasmModule,
    code: CirModule,
    options: DexOptions,
    locations: SourceLocations,
    executor: ParallelTaskExecutor,
): LoweredDex = runBlocking {

    val backend = DexBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = backend.typePlanner().plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
    val plan = backend.linkPlanner().link(types, code, summaries)
    val typeClasses = backend.moduleEmitter.typeClasses(module, types).getOrElse { failure -> error("$failure") }
    val trapSites = if (options.stacktraces) TrapSiteSource(module, code, locations, TrapSourceLocator()) else null
    val outcomes = CompileSchedule(executor, SilentShapeLedger(), backend).emit(plan, trapSites).getOrElse { failure -> error("$failure") }
    val rejected = outcomes.rejected()
    check(rejected.isEmpty()) { "cannot generate functions: $rejected" }
    val sealed = backend.moduleEmitter.seal(plan, typeClasses, outcomes, SourceFacts(module), executor).getOrElse { failure -> error("$failure") }

    LoweredDex(sealed.dexFiles, sealed.resources.associate { resource -> resource.path to resource.bytes })
}
