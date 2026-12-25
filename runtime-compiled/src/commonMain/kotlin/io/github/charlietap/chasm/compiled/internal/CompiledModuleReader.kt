package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.HeapTypeDecoder
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes._module

internal fun compiledModuleReader(): CompiledModuleReader {
    return CompiledModuleReader(
        abi = COMPILED_RUNTIME_ABI,
        target = platformTarget(),
        byteArrayLayout = VmByteArrayLayout(),
        ownership = ClassOwnership(),
        settings = RuntimeSettings(),
        trapSites = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener()),
        initializer = SharedCodeClassInitializer(),
        ownedClasses = OwnedClassResolver(),
        loaderClasses = LoaderClassResolver(),
        tables = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())),
        definitions = ModuleDefinitions(),
        plans = InstantiationPlanReader(ProgramDecoder(HeapTypeDecoder())),
    )
}

internal expect fun platformTarget(): ArtifactTarget

internal class CompiledModuleReader(
    private val abi: Int,
    private val target: ArtifactTarget,
    private val byteArrayLayout: ByteArrayLayout,
    private val ownership: ClassOwnership,
    private val settings: RuntimeSettings,
    private val trapSites: TrapSitesReader,
    private val initializer: CodeClassInitializer,
    private val ownedClasses: ClassResolver,
    private val loaderClasses: ClassResolver,
    private val tables: ModuleTableOpener,
    private val definitions: ModuleDefinitions,
    private val plans: InstantiationPlanReader,
) {

    fun read(
        compiled: CompiledModule,
        resources: ModuleResources,
        artifact: ClassLoader?,
    ): ChasmResult<Module, CompiledModuleError> {

        val compiledAbi = try {
            compiled.runtimeAbi()
        } catch (_: LinkageError) {
            return incompatible("the module was compiled for an older runtime")
        }
        if (compiledAbi != abi) {
            return incompatible("the module was compiled for runtime ABI $compiledAbi but this runtime supports $abi")
        }

        val compiledTarget = compiled.target()
        if (compiledTarget != target.code) {
            return incompatible("the module was compiled for ${name(compiledTarget)} but this runtime runs on ${name(target.code)}")
        }

        val eagerly = compiled.initializesEagerly()
        val classes = if (artifact != null || eagerly) compiled.classes().asList() else emptyList()
        if (artifact != null && !eagerly) {
            val foreign = ownership.foreignClass(classes, artifact)
            if (foreign != null) {
                return malformed(
                    "class $foreign of the module is missing from the input, does not link, or is defined by another class loader",
                )
            }
        }

        val pinned = compiled.byteArrayBaseOffset()
        if (pinned != UNPINNED_OFFSET) {
            val vmOffset = byteArrayLayout.baseOffset()
            if (pinned != vmOffset) {
                return incompatible("the module reads byte arrays at offset $pinned but this VM keeps them at $vmOffset")
            }
        }

        val config = settings.config(compiled) ?: return malformed("the module's settings are invalid")
        val root = compiled.resourceRoot()

        val opened = when (val opening = tables.open(resources, root, compiled.moduleKey())) {
            is ChasmResult.Success -> opening.result
            is ChasmResult.Error -> return opening
        }

        val sites = when (val loaded = trapSites.read(resources, root, compiled, config.stacktraces)) {
            is ChasmResult.Success -> loaded.result
            is ChasmResult.Error -> return loaded
        }

        val declared = opened.declared
        val resolver = if (artifact != null) ownedClasses else loaderClasses
        val eagerClasses = EagerClasses(compiled.javaClass.classLoader, if (eagerly) classes else emptyList(), resolver, initializer)
        val payload = CompiledModulePayload(compiled, config, opened.table, declared, opened.data, opened.payloadLength, root, resources, sites, eagerClasses, plans)

        return ChasmResult.Success(_module(definitions.imports(declared), definitions.exports(declared), payload))
    }

    private fun name(code: Int): String {
        return when (code) {
            ArtifactTarget.HOTSPOT.code -> "HotSpot"
            ArtifactTarget.ART.code -> "ART"
            else -> "target $code"
        }
    }
}
