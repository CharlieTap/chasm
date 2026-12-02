package io.github.charlietap.chasm.dex

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.dexFileName
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiler.backend.dex.DexBackend
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.backend.module.LinkPlanner
import io.github.charlietap.chasm.compiler.backend.module.TypePlanner
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.driver.ArtifactDestination
import io.github.charlietap.chasm.compiler.driver.ClassNames
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.driver.CompileFailureMessages
import io.github.charlietap.chasm.compiler.driver.CompileSchedule
import io.github.charlietap.chasm.compiler.driver.FailureStage
import io.github.charlietap.chasm.compiler.driver.ModuleCompilation
import io.github.charlietap.chasm.compiler.driver.ModuleInput
import io.github.charlietap.chasm.compiler.driver.ModulePreparation
import io.github.charlietap.chasm.compiler.driver.ModuleSources
import io.github.charlietap.chasm.compiler.driver.StagedArtifact
import io.github.charlietap.chasm.compiler.driver.StagedFile
import io.github.charlietap.chasm.compiler.driver.TrapSiteSource
import io.github.charlietap.chasm.compiler.driver.compileExecutor
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSiteTables
import io.github.charlietap.chasm.declarations.moduleInfo
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.dex.CompileError.Stage
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.file.Path

suspend fun compile(
    input: ByteArray,
    output: DexOutput,
    config: CompileConfig,
): ChasmResult<CompiledModuleInfo, CompileError> {
    return withContext(Dispatchers.Default) {
        dexCompilation().compile(ModuleInput.Bytes(input), output, config)
    }
}

suspend fun compile(
    input: Path,
    output: DexOutput,
    config: CompileConfig,
): ChasmResult<CompiledModuleInfo, CompileError> {
    return withContext(Dispatchers.Default) {
        dexCompilation().compile(ModuleInput.File(input), output, config)
    }
}

internal fun dexCompilation(): DexCompilation {
    return DexCompilation(ClassNames()) { options ->
        val backend = DexBackend(options)
        moduleCompilation(backend, backend.typePlanner(), backend.linkPlanner())
    }
}

internal fun <F> moduleCompilation(
    backend: TargetBackend<F>,
    typePlanner: TypePlanner,
    linkPlanner: LinkPlanner,
): ModuleCompilation<F> {

    val trapSites = TrapSiteSource(::WasmFunctionBodyOffsets, ::TrapSiteTables)

    return ModuleCompilation(
        sources = ModuleSources(::WasmModuleDecoder, ::WasmModuleDecoder, ::WasmModuleValidator),
        trapSites = trapSites,
        preparation = ModulePreparation(compileExecutor, typePlanner, backend.moduleEmitter, trapSites),
        linkPlanner = linkPlanner,
        schedule = CompileSchedule(compileExecutor, SilentShapeLedger(), backend),
        emitter = backend.moduleEmitter,
        executor = compileExecutor,
    )
}

internal class DexCompilation(
    private val classNames: ClassNames,
    private val compilation: (DexOptions) -> ModuleCompilation<*>,
) {

    suspend fun compile(
        input: ModuleInput,
        output: DexOutput,
        config: CompileConfig,
    ): ChasmResult<CompiledModuleInfo, CompileError> {

        if (!classNames.valid(config.className)) {
            return error(Stage.CONFIGURATION, "\"${config.className}\" is not a Java class name")
        }

        val runtime = config.runtime
        val options = DexOptions(
            entryClass = config.className,
            runtime = runtime,
            byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET,
        )
        val artifact = compilation(options).compile(input, runtime).getOrElse { failure -> return error(failure) }
        currentCoroutineContext().ensureActive()

        val sealed = artifact.module
        val staged = StagedArtifact(sealed.dexFiles.mapIndexed { index, bytes -> StagedFile(dexFileName(index), bytes) }, sealed.resources)
        val files = staged.fileNames
        val resources = staged.resourcePaths
        staged.commit(DexArtifactDestination(output)).getOrElse { failure -> return error(Stage.OUTPUT, "cannot write the compiled module: ${failure.message}") }

        val info = moduleInfo(artifact.declarations)

        return ChasmResult.Success(
            CompiledModuleInfo(
                config = config,
                imports = info.imports,
                exports = info.exports,
                runtimeAbi = COMPILED_RUNTIME_ABI,
                compilerVersion = BuildConfig.VERSION,
                sourceHash = artifact.sourceHash,
                diagnostics = if (runtime.stacktraces) {
                    Diagnostics(trapSitesResource(config.className.replace('.', '/')))
                } else {
                    null
                },
                classes = sealed.classes,
                dexFiles = files,
                resources = resources,
            ),
        )
    }

    private fun error(failure: CompileFailure): ChasmResult.Error<CompileError> {

        val text = CompileFailureMessages().of(failure)
        val stage = when (text.stage) {
            FailureStage.INPUT -> Stage.INPUT
            FailureStage.DECODE -> Stage.DECODE
            FailureStage.VALIDATION -> Stage.VALIDATION
            FailureStage.CONFIGURATION -> Stage.CONFIGURATION
            FailureStage.GENERATION -> Stage.GENERATION
        }

        return error(stage, text.message, text.functions)
    }

    private fun error(
        stage: Stage,
        message: String,
        functions: List<Int> = emptyList(),
    ): ChasmResult.Error<CompileError> {
        return ChasmResult.Error(CompileError(message, stage, functions))
    }
}

internal class DexArtifactDestination(
    private val output: DexOutput,
) : ArtifactDestination {

    override fun write(
        files: List<StagedFile>,
        resources: List<StagedResource>,
    ) {
        files.forEach { file -> output.dexFile(file.name, file.bytes) }
        resources.forEach { resource -> output.resource(resource.path, resource.bytes) }
        (output as? AtomicDexOutput)?.commit()
    }

    override fun discard() {
        (output as? AtomicDexOutput)?.discard()
    }
}
