package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.TrapSitesEncoder
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.ModuleResourceWriter
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionMethod
import io.github.charlietap.chasm.compiler.backend.module.ClassPlanner
import io.github.charlietap.chasm.compiler.backend.module.EntryPlanner
import io.github.charlietap.chasm.compiler.backend.module.FilePartition
import io.github.charlietap.chasm.compiler.backend.module.FunctionMethods
import io.github.charlietap.chasm.compiler.backend.module.LinkPlanner
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.SignaturePlanner
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.chasm.parallel.ParallelismPolicy

@InternalChasmApi
class ClassBackend(
    private val options: JvmOptions,
) : TargetBackend<Nothing> {

    internal val klaases = KlaasFactory()

    override val profile: TargetProfile = classProfile(options)

    override val parallelism: ParallelismPolicy = CLASS_PARALLELISM

    override val moduleEmitter: ModuleEmitter<Nothing> = ClassModuleEmitter(
        backend = this,
        signatureLowerer = SignatureClassLowerer(),
        entryLowerer = EntryClassLowerer(),
        constantsLowerer = ConstantsClassLowerer(),
        bindingLowerer = BindingClassLowerer(),
        moduleClassLowerer = ModuleClassFileLowerer(),
        structsLowerer = ModuleStructMethodsLowerer(),
        structGroupsLowerer = StructGroupClassesLowerer(),
        moduleResources = ModuleResourceWriter(ModuleTableWriter()),
        trapSitesStamper = TrapSitesStamper(),
        trapSitesEncoder = TrapSitesEncoder(),
    )

    fun typePlanner(): TypePlanner {
        return TypePlanner(profile.storage, profile.target)
    }

    fun linkPlanner(processors: Int): LinkPlanner {

        val entryPath = options.entryClass.replace('.', '/')
        val names = GeneratedClassNames(entryPath)
        val bindingType = bindingClassDescriptor(entryPath)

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
                methods = FunctionMethods { owner, function, type -> functionMethod(owner, bindingType, function, type) },
                partition = FilePartition { work -> work.indices.map { batch -> batch..batch } },
            ),
            binding = profile.binding,
        )
    }

    override fun unitWriters(
        plan: ModulePlan,
        signatures: StagedCode<Nothing>,
        helpers: ChunkHelpers<Nothing>,
        ledger: ShapeLedger,
    ): UnitWriters<Nothing> {
        return ClassUnitWriters(context(plan), helpers, ledger)
    }

    internal fun typeContext(types: TypePlan): ClassTypeContext {
        return ClassTypeContext(types, options, klaases)
    }

    internal fun context(plan: ModulePlan): ClassModuleContext {
        return ClassModuleContext(plan, options, profile, klaases)
    }

    private companion object {
        val CLASS_PARALLELISM = ParallelismPolicy(minimumWork = 8_000, workPerWorker = 4_000, maximumWorkers = 16)
    }
}
