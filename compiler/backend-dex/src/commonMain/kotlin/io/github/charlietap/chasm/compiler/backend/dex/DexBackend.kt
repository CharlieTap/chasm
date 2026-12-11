package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.TrapSitesEncoder
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.ModuleResourceWriter
import io.github.charlietap.chasm.compiler.backend.dex.abi.functionMethod
import io.github.charlietap.chasm.compiler.backend.module.ClassPlanner
import io.github.charlietap.chasm.compiler.backend.module.EntryPlanner
import io.github.charlietap.chasm.compiler.backend.module.FilePartition
import io.github.charlietap.chasm.compiler.backend.module.FunctionMethods
import io.github.charlietap.chasm.compiler.backend.module.LinkPlanner
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.SignaturePlanner
import io.github.charlietap.chasm.compiler.backend.module.TypePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.dexter.DexFragment

@InternalChasmApi
class DexBackend(
    private val options: DexOptions,
) : TargetBackend<DexFragment> {

    override val profile: TargetProfile = dexProfile(options)

    override val parallelism: ParallelismPolicy = loweringParallelism()

    internal val dexters = DexterFactory(options.dexterLimits)

    internal val entryPath = options.entryClass.replace('.', '/')

    internal val names = GeneratedClassNames(entryPath)

    internal val gcHeapLimit: Long? = options.runtime.limits.memory.gcHeap?.value

    private val contexts = DexModuleContexts(options, profile, dexters)

    override val moduleEmitter: ModuleEmitter<DexFragment> = moduleEmitter(EntryClassLowerer(), InstallEntriesLowerer())

    internal fun moduleEmitter(
        entryLowerer: EntryLowerer,
        installLowerer: InstallLowerer,
    ): DexModuleEmitter {
        return DexModuleEmitter(
            contexts = contexts,
            names = names,
            entryPath = entryPath,
            referenceDescriptor = profile.referenceDescriptor,
            entryLowerer = entryLowerer,
            installLowerer = installLowerer,
            moduleResources = ModuleResourceWriter(ModuleTableWriter()),
            trapSitesStamper = TrapSitesStamper(),
            trapSitesEncoder = TrapSitesEncoder(),
        )
    }

    fun typePlanner(): TypePlanner {
        return TypePlanner(profile.storage, profile.target)
    }

    fun linkPlanner(
        processors: Int = availableParallelProcessors(),
        parallelism: ParallelismPolicy = this.parallelism,
    ): LinkPlanner {

        val bindingType = names.rootBinding()
        val files = checkNotNull(profile.files)

        return LinkPlanner(
            signatures = SignaturePlanner(names, profile.referenceDescriptor),
            entries = EntryPlanner(profile.entries, profile.referenceDescriptor),
            classes = ClassPlanner(
                names = names,
                batchInstructions = profile.batches.instructions,
                batchFunctions = profile.batches.functions,
                chunkGroupInstructions = profile.limits.chunkGroupInstructions,
                helpedGroups = true,
                parallelism = parallelism,
                processors = processors,
                methods = FunctionMethods { owner, function, type -> functionMethod(owner, bindingType, function, type, profile.referenceDescriptor) },
                partition = FilePartition { work -> contiguousFiles(work, files) },
            ),
            binding = profile.binding,
        )
    }

    override fun unitWriters(
        plan: ModulePlan,
        signatures: StagedCode<DexFragment>,
        helpers: ChunkHelpers<DexFragment>,
        ledger: ShapeLedger,
    ): UnitWriters<DexFragment> {
        return DexUnitWriters(context(plan), helpers, ledger)
    }

    internal fun context(plan: ModulePlan): DexModuleContext {
        return contexts.context(plan)
    }
}
