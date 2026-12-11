package io.github.charlietap.chasm.compiler.backend.dex

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.TrapSitesEncoder
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiled.format.UNSET_LONG
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.binaryName
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.ModuleResourceWriter
import io.github.charlietap.chasm.compiler.backend.analysis.gc.UnsupportedShape
import io.github.charlietap.chasm.compiler.backend.dex.abi.DexReferences
import io.github.charlietap.chasm.compiler.backend.dex.gc.ConstantsWriter
import io.github.charlietap.chasm.compiler.backend.dex.lower.LoweringRejection
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.compiler.backend.module.EntryGroup
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.FunctionOutcomes
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.DexterException

internal class DexModuleEmitter(
    private val contexts: DexModuleContexts,
    private val names: GeneratedClassNames,
    private val entryPath: String,
    private val referenceDescriptor: String,
    private val entryLowerer: EntryLowerer,
    private val installLowerer: InstallLowerer,
    private val moduleResources: ModuleResourceWriter,
    private val trapSitesStamper: TrapSitesStamper,
    private val trapSitesEncoder: TrapSitesEncoder,
) : ModuleEmitter<DexFragment> {

    override fun typeClasses(
        module: Module,
        types: TypePlan,
    ): Result<StagedCode<DexFragment>, EmissionFailure> {
        return Ok(writeTypeClasses(types))
    }

    override fun signatures(plan: ModulePlan): Result<StagedCode<DexFragment>, EmissionFailure> {

        val signatures = plan.signatures
        val classes = List(signatures.count) { index -> signatures.signatureClass(SignatureId(index)) }

        return Ok(StagedCode(generated = classes))
    }

    override fun entries(
        plan: ModulePlan,
        groups: List<EntryGroup>,
    ): Result<StagedCode<DexFragment>, EmissionFailure> {

        val references = DexReferences()
        val classGroups = groups.map { group -> entryClassGroup(plan, group, references) }

        return emitting {
            val written = ClassBoundaryFragments(contexts.dexters.create()) { file, group: EntryClassGroup -> entryLowerer.lower(file, group, entryPath, names.rootBinding()) }
                .write(classGroups)
            StagedCode(generated = written.results, fragments = written.fragments)
        }
    }

    override suspend fun seal(
        plan: ModulePlan,
        typeClasses: StagedCode<DexFragment>,
        outcomes: FunctionOutcomes<DexFragment>,
        source: SourceFacts,
        executor: ParallelTaskExecutor,
    ): Result<SealedModule, EmissionFailure> {
        return emitting { sealModule(contexts.context(plan), typeClasses, outcomes, source, executor) }
    }

    private fun writeTypeClasses(types: TypePlan): StagedCode<DexFragment> {

        val structClasses = StructsWriter(names, types.lanes).owners()
        val constants = names.constants().takeIf { types.constants.needed }

        return StagedCode(generated = structClasses + listOfNotNull(constants), resources = emptyList())
    }

    private suspend fun sealModule(
        context: DexModuleContext,
        typeClasses: StagedCode<DexFragment>,
        outcomes: FunctionOutcomes<DexFragment>,
        source: SourceFacts,
        executor: ParallelTaskExecutor,
    ): SealedModule {

        val types = TypeClassesWriter(source.module, context.plan.types, context.names, context.gcHeapLimit)
        val resource = moduleResources.write(context.plan.types, context.plan.binding, outcomes.facts.used)
        val trapSitesBytes = trapSitesBytes(context, outcomes)
        val trapSitesStamp = trapSitesBytes?.let(trapSitesStamper::stamp) ?: UNSET_LONG
        val written = if (context.plan.classes.files.size == 1) {
            singleFile(context, types, outcomes, resource.key, trapSitesStamp)
        } else {
            plannedFiles(context, types, outcomes, executor, resource.key, trapSitesStamp)
        }

        return SealedModule(
            moduleClass = binaryName(context.names.module()),
            classes = (written.value + context.names.module()).map(::binaryName),
            classFiles = emptyList(),
            dexFiles = written.files,
            resources = listOf(StagedResource(moduleResource(context.entryPath), resource.bytes)) + resources(context, trapSitesBytes),
        )
    }

    private fun singleFile(
        context: DexModuleContext,
        types: TypeClassesWriter,
        outcomes: FunctionOutcomes<DexFragment>,
        moduleKey: Long,
        trapSitesStamp: Long,
    ): WrittenFiles<List<String>> {

        val assembly = DexFileAssembly(context.dexters)
        val code = codeFragments(outcomes, file = 0)
        val direct = assembly.writeAfter(code) { destination ->
            writeMetadata(context, destination, types, outcomes, writeEntries(context, destination, outcomes), moduleKey, trapSitesStamp)
        }
        if (direct != null) {
            return direct
        }

        val entryFragments = FragmentMetadataClasses(context.dexters)
        val entries = writeEntries(context, entryFragments, outcomes)
        val metadata = FragmentMetadataClasses(context.dexters)
        val generated = writeMetadata(context, metadata, types, outcomes, entries, moduleKey, trapSitesStamp)

        return WrittenFiles(assembly.assemble(code + entryFragments.fragments + metadata.fragments), generated)
    }

    private suspend fun plannedFiles(
        context: DexModuleContext,
        types: TypeClassesWriter,
        outcomes: FunctionOutcomes<DexFragment>,
        executor: ParallelTaskExecutor,
        moduleKey: Long,
        trapSitesStamp: Long,
    ): WrittenFiles<List<String>> {

        val files = context.plan.classes.files
        val finished = List(files.size) { ArrayList<ByteArray>() }
        val fragments = List(files.size) { ArrayList<DexFragment>() }
        for (unit in outcomes.units) {
            finished[unit.unit.file] += unit.code.dexFiles
            fragments[unit.unit.file] += unit.code.fragments
        }

        val assembled = files.indices.filter { file -> fragments[file].isNotEmpty() }
        val hasEntries = context.plan.entries.groups.isNotEmpty()
        val collectedEntries = if (hasEntries) collectEntries(context, outcomes) else WrittenEntries(emptySet(), emptyMap())

        val tasks = ArrayList<ParallelTaskScope.() -> WrittenFiles<List<String>>>()
        assembled.forEach { file ->
            tasks += { WrittenFiles(DexFileAssembly(context.dexters).assemble(fragments[file]), emptyList()) }
        }
        val entriesTask = tasks.size
        if (hasEntries) {
            tasks += {
                val entries = ownFile(context) { destination -> addEntryFragments(destination, outcomes) }
                WrittenFiles(entries.files, emptyList())
            }
        }
        val metadataTask = tasks.size
        tasks += { ownFile(context) { destination -> writeMetadata(context, destination, types, outcomes, collectedEntries, moduleKey, trapSitesStamp) } }

        val results = executor.execute(tasks)
        assembled.forEachIndexed { index, file -> finished[file] += results[index].files }
        val entryFiles = if (hasEntries) results[entriesTask].files else emptyList()
        val metadata = results[metadataTask]

        return WrittenFiles(finished.flatten() + entryFiles + metadata.files, metadata.value)
    }

    private fun <T> ownFile(
        context: DexModuleContext,
        writeClasses: (MetadataClasses) -> T,
    ): WrittenFiles<T> {

        val assembly = DexFileAssembly(context.dexters)
        val direct = assembly.writeAfter(emptyList(), writeClasses)
        if (direct != null) {
            return direct
        }

        val fragments = FragmentMetadataClasses(context.dexters)
        val value = writeClasses(fragments)

        return WrittenFiles(assembly.assemble(fragments.fragments), value)
    }

    private fun codeFragments(
        outcomes: FunctionOutcomes<DexFragment>,
        file: Int,
    ): List<DexFragment> {

        return outcomes.units.filter { unit -> unit.unit.file == file }.flatMap { unit -> unit.code.fragments }
    }

    private fun collectEntries(
        context: DexModuleContext,
        outcomes: FunctionOutcomes<DexFragment>,
    ): WrittenEntries {

        val refs = arrayOfNulls<EntryRef>(context.functionCount)
        val classes = LinkedHashSet<String>()
        val groups = context.plan.entries.groups
        var next = 0
        for (staged in outcomes.entries) {
            for (descriptor in staged.generated) {
                classes += descriptor
                groups[next++].members.forEachIndexed { id, member -> refs[member] = EntryRef(descriptor, id) }
            }
        }

        val ordered = LinkedHashMap<Int, EntryRef>()
        refs.forEachIndexed { function, entry -> if (entry != null) ordered[function] = entry }

        return WrittenEntries(classes, ordered)
    }

    private fun writeEntries(
        context: DexModuleContext,
        destination: MetadataClasses,
        outcomes: FunctionOutcomes<DexFragment>,
    ): WrittenEntries {

        addEntryFragments(destination, outcomes)

        return collectEntries(context, outcomes)
    }

    private fun addEntryFragments(
        destination: MetadataClasses,
        outcomes: FunctionOutcomes<DexFragment>,
    ) {
        for (staged in outcomes.entries) {
            staged.fragments.forEach(destination::add)
        }
    }

    private fun writeMetadata(
        context: DexModuleContext,
        destination: MetadataClasses,
        types: TypeClassesWriter,
        outcomes: FunctionOutcomes<DexFragment>,
        entries: WrittenEntries,
        moduleKey: Long,
        trapSitesStamp: Long,
    ): List<String> {

        val structClasses = types.writeStructs(destination)
        val bindingClasses = BindingWriter(context.plan.binding, context.names).write(destination, outcomes.facts.used)
        val installEntries = installLowerer.lower(destination, context.entryPath, context.bindingType, entries.refs)
        val constants = types.writeConstants(destination)

        val chunkClasses = context.functions.flatMap { function ->
            (outcomes.outcome(function.index.index) as? FunctionOutcome.Emitted)?.classes.orEmpty()
        }
        val signatures = context.plan.signatures
        val signatureClasses = List(signatures.count) { index -> signatures.signatureClass(SignatureId(index)) }
        val codeClasses = context.batches.indices.map(context.names::code) + chunkClasses
        val generated = codeClasses + signatureClasses + entries.classes + installEntries + bindingClasses +
            structClasses + listOfNotNull(constants)
        val offset = if (outcomes.facts.embedsByteArrayBase) {
            checkNotNull(context.options.byteArrayBaseOffset)
        } else {
            UNPINNED_OFFSET
        }
        ModuleClassWriter(context, offset, trapSitesStamp)
            .write(destination, moduleKey, structClasses, generated.map(::binaryName), installEntries, constants)

        return generated
    }

    private fun trapSitesBytes(
        context: DexModuleContext,
        outcomes: FunctionOutcomes<DexFragment>,
    ): ByteArray? {

        if (!context.options.stacktraces) {
            return null
        }

        val sites = context.functions.map { function -> outcomes.trapSites(function.index.index) }

        return trapSitesEncoder.encode(context.spaces.importedFunctionCount, sites)
    }

    private fun resources(
        context: DexModuleContext,
        trapSitesBytes: ByteArray?,
    ): List<StagedResource> {

        val resources = ArrayList<StagedResource>()
        if (trapSitesBytes != null) {
            resources += StagedResource(trapSitesResource(context.entryPath), trapSitesBytes)
        }

        return resources
    }

    private fun entryClassGroup(
        plan: ModulePlan,
        group: EntryGroup,
        references: DexReferences,
    ): EntryClassGroup {

        val signatures = plan.signatures

        return EntryClassGroup(
            number = group.number,
            shape = group.shape,
            signature = if (group.signature.exists) signatures.signatureClass(group.signature) else null,
            members = group.members.map { function -> LoweredFunction(function, references.of(plan.classes.method(FunctionIndex(function)))) },
            referenceDescriptor = referenceDescriptor,
        )
    }
}

internal class EntryRef(
    val descriptor: String,
    val id: Int,
)

internal class TypeClassesWriter(
    private val module: Module,
    private val types: TypePlan,
    private val names: GeneratedClassNames,
    private val gcHeapLimit: Long?,
) {

    fun writeStructs(destination: MetadataClasses): List<String> {
        return StructsWriter(names, types.lanes).write(destination)
    }

    fun writeConstants(destination: MetadataClasses): String? {

        val constants = names.constants().takeIf { types.constants.needed } ?: return null
        ConstantsWriter(module, types.storage, types.constants, types.sizes, gcHeapLimit).write(destination, constants)

        return constants
    }
}

internal class WrittenEntries(
    val classes: Set<String>,
    val refs: Map<Int, EntryRef>,
)

private inline fun <T> emitting(write: () -> T): Result<T, EmissionFailure> {
    return try {
        Ok(write())
    } catch (tooLarge: DexterException) {
        Err(EmissionFailure.TooLarge(tooLarge.message ?: tooLarge.toString()))
    } catch (unsupported: LoweringRejection) {
        Err(EmissionFailure.Unsupported(unsupported.message.orEmpty()))
    } catch (unsupported: UnsupportedShape) {
        Err(EmissionFailure.Unsupported(unsupported.message.orEmpty()))
    }
}
