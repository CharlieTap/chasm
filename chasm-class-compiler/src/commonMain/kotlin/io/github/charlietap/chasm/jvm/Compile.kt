package io.github.charlietap.chasm.jvm

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.trapLinesResource
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiler.backend.jvm.ClassBackend
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.compiler.backend.jvm.MemoryLowering
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.DexUnitSizeCounter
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
import io.github.charlietap.chasm.compiler.driver.FailureKind
import io.github.charlietap.chasm.compiler.driver.ModuleCompilation
import io.github.charlietap.chasm.compiler.driver.ModuleInput
import io.github.charlietap.chasm.compiler.driver.ModulePreparation
import io.github.charlietap.chasm.compiler.driver.ModuleSources
import io.github.charlietap.chasm.compiler.driver.StagedArtifact
import io.github.charlietap.chasm.compiler.driver.StagedFile
import io.github.charlietap.chasm.compiler.driver.compileDecodePolicy
import io.github.charlietap.chasm.compiler.driver.compileExecutor
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.declarations.moduleInfo
import io.github.charlietap.chasm.decoder.ParallelWasmModuleDecoder
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.file.Path

suspend fun compile(
    input: Path,
    output: ClassOutput,
    config: CompileConfig,
): ChasmResult<CompiledModuleInfo, CompileError> {
    return withContext(Dispatchers.Default) {
        classCompilation().compile(ModuleInput.File(input), output, config)
    }
}

suspend fun compile(
    input: ByteArray,
    output: ClassOutput,
    config: CompileConfig,
): ChasmResult<CompiledModuleInfo, CompileError> {
    return withContext(Dispatchers.Default) {
        classCompilation().compile(ModuleInput.Bytes(input), output, config)
    }
}

internal fun classCompilation(): ClassCompilation {
    return ClassCompilation(ClassNames()) { options ->
        val backend = ClassBackend(options)
        moduleCompilation(backend, backend.typePlanner(), backend.linkPlanner(compileExecutor.parallelism), compileExecutor)
    }
}

internal fun <F> moduleCompilation(
    backend: TargetBackend<F>,
    typePlanner: TypePlanner,
    linkPlanner: LinkPlanner,
    executor: ParallelTaskExecutor,
): ModuleCompilation<F> {
    return ModuleCompilation(
        sources = ModuleSources(::ParallelWasmModuleDecoder, executor, compileDecodePolicy),
        preparation = ModulePreparation(executor, typePlanner, backend.moduleEmitter),
        linkPlanner = linkPlanner,
        schedule = CompileSchedule(executor, SilentShapeLedger(), backend),
        emitter = backend.moduleEmitter,
        executor = executor,
        trapSourceLocator = TrapSourceLocator(),
    )
}

internal class ClassCompilation(
    private val classNames: ClassNames,
    private val compilation: (JvmOptions) -> ModuleCompilation<*>,
) {

    suspend fun compile(
        input: ModuleInput,
        output: ClassOutput,
        config: CompileConfig,
    ): ChasmResult<CompiledModuleInfo, CompileError> {

        if (!classNames.valid(config.className)) {
            return ChasmResult.Error(CompileError.InvalidConfiguration("\"${config.className}\" is not a Java class name"))
        }

        return try {
            write(input, output, config)
        } catch (limit: JarEntryLimitExceeded) {
            ChasmResult.Error(CompileError.OutputFailed("the module needs more than 65,534 jar entries, which one jar cannot hold: write it with ClassOutput.directory(...)"))
        }
    }

    private suspend fun write(
        input: ModuleInput,
        output: ClassOutput,
        config: CompileConfig,
    ): ChasmResult<CompiledModuleInfo, CompileError> {

        val artifact = compilation(jvmOptions(config)).compile(input, config.runtime).getOrElse { failure -> return error(failure) }
        currentCoroutineContext().ensureActive()

        val sealed = artifact.module
        val rules = shrinkerRules(config)
        val rulesResource = if (rules.isNotEmpty()) listOf(StagedResource("META-INF/proguard/${config.className}.pro", rules.encodeToByteArray())) else emptyList()
        val staged = StagedArtifact(sealed.classFiles.map { generated -> StagedFile(generated.internalName.replace('/', '.'), generated.bytes) }, sealed.resources + rulesResource)
        val classes = staged.fileNames
        val resources = staged.resourcePaths
        currentCoroutineContext().ensureActive()
        staged.commit(ClassArtifactDestination(output)).getOrElse { failure ->
            return ChasmResult.Error(CompileError.OutputFailed("cannot write the compiled module: ${failure.message}"))
        }

        val info = moduleInfo(artifact.declarations)
        val resourceRoot = config.className.replace('.', '/')
        return ChasmResult.Success(
            CompiledModuleInfo(
                config = config,
                imports = info.imports,
                exports = info.exports,
                runtimeAbi = COMPILED_RUNTIME_ABI,
                compilerVersion = BuildConfig.VERSION,
                sourceHash = artifact.sourceHash,
                diagnostics = if (config.runtime.stacktraces) {
                    Diagnostics(trapSitesResource(resourceRoot), trapLinesResource(resourceRoot))
                } else {
                    null
                },
                classes = classes,
                resources = resources,
                shrinkerRules = rules,
                baselineProfileRules = baselineProfileRules(config),
            ),
        )
    }

    private fun error(failure: CompileFailure): ChasmResult.Error<CompileError> {

        val description = CompileFailureMessages().of(failure)

        return ChasmResult.Error(
            when (description.kind) {
                FailureKind.UNREADABLE -> CompileError.Unreadable(description.message)
                FailureKind.MALFORMED -> CompileError.Malformed(description.message)
                FailureKind.INVALID -> CompileError.Invalid(description.message)
                FailureKind.LIMIT_EXCEEDED -> CompileError.LimitExceeded(description.message)
                FailureKind.UNSUPPORTED -> CompileError.Unsupported(description.message, description.functionIndices)
                FailureKind.GENERATION_FAILED -> CompileError.GenerationFailed(description.message, description.functionIndices)
            },
        )
    }
}

private fun jvmOptions(config: CompileConfig): JvmOptions {
    return when (config.target) {
        CompileTarget.HOTSPOT -> JvmOptions(
            entryClass = config.className,
            runtime = config.runtime,
            memory = MemoryLowering.BYTE_BUFFER,
            sizeCounter = BytecodeSizeCounter(),
            target = ArtifactTarget.HOTSPOT,
        )
        CompileTarget.ART -> JvmOptions(
            entryClass = config.className,
            runtime = config.runtime,
            memory = MemoryLowering.UNSAFE,
            sizeCounter = DexUnitSizeCounter(),
            target = ArtifactTarget.ART,
        )
    }
}

internal class ClassArtifactDestination(
    private val output: ClassOutput,
) : ArtifactDestination {

    override fun write(
        files: List<StagedFile>,
        resources: List<StagedResource>,
    ) {
        files.forEach { file -> output.classFile(file.name, file.bytes) }
        resources.forEach { resource -> output.resource(resource.path, resource.bytes) }
        (output as? StagedClassOutput)?.commit()
    }

    override fun discard() {
        (output as? StagedClassOutput)?.discard()
    }
}
