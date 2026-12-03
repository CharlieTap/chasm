package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.dataResource
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiled.format.writeTrapSites
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.entriesClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.declarations.DeclarationsLowerer
import io.github.charlietap.chasm.compiler.backend.module.EntryGroup
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.FunctionOutcomes
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.KlaasClassFullException
import java.io.ByteArrayOutputStream
import java.io.OutputStream

internal class ClassModuleEmitter(
    private val backend: ClassBackend,
    private val signatureLowerer: SignatureLowerer,
    private val entryLowerer: EntryLowerer,
    private val constantsLowerer: ConstantsLowerer,
    private val bindingLowerer: BindingLowerer,
    private val declarationsLowerer: DeclarationsLowerer,
    private val moduleClassLowerer: ModuleClassLowerer,
    private val structsLowerer: ModuleStructsLowerer,
    private val structGroupsLowerer: StructGroupsLowerer,
) : ModuleEmitter<Nothing> {

    override fun typeClasses(
        module: Module,
        types: TypePlan,
    ): Result<StagedCode<Nothing>, EmissionFailure> {
        return try {
            Ok(writeTypeClasses(backend.typeContext(types), module, types))
        } catch (full: KlaasClassFullException) {
            Err(EmissionFailure.TooLarge(supportClassFullMessage(full)))
        }
    }

    override fun signatures(plan: ModulePlan): Result<StagedCode<Nothing>, EmissionFailure> {
        return try {
            val signatures = plan.signatures
            val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
            val symbols = ClassSymbols()
            val classes = List(signatures.count) { index ->
                val id = SignatureId(index)
                val signature = signatures.signatureClass(id)
                StagedClass(internalName(signature), signatureLowerer.lower(klaas, symbols, signature, signatures.typedCall(id)))
            }
            Ok(StagedCode(generated = classes.map(StagedClass::internalName), classes = classes))
        } catch (full: KlaasClassFullException) {
            Err(EmissionFailure.TooLarge(supportClassFullMessage(full)))
        }
    }

    override fun entries(
        plan: ModulePlan,
        groups: List<EntryGroup>,
    ): Result<StagedCode<Nothing>, EmissionFailure> {
        return try {
            val context = backend.context(plan)
            val signatures = plan.signatures
            val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
            val symbols = ClassSymbols()
            val classes = groups.map { group ->
                val entry = entriesClassDescriptor(context.entryPath, group.number)
                val signature = if (group.signature.exists) signatures.signatureClass(group.signature) else null
                val methods = group.members.map { function -> context.functionMethod(FunctionIndex(function)) }
                StagedClass(internalName(entry), entryLowerer.lower(klaas, symbols, context, entry, methods, group.shape, signature))
            }
            Ok(StagedCode(generated = classes.map(StagedClass::internalName), classes = classes))
        } catch (full: KlaasClassFullException) {
            Err(EmissionFailure.TooLarge(supportClassFullMessage(full)))
        }
    }

    override suspend fun seal(
        plan: ModulePlan,
        typeClasses: StagedCode<Nothing>,
        outcomes: FunctionOutcomes<Nothing>,
        source: SourceFacts,
        executor: ParallelTaskExecutor,
    ): Result<SealedModule, EmissionFailure> {
        return try {
            Ok(sealModule(backend.context(plan), typeClasses, outcomes, source))
        } catch (full: KlaasClassFullException) {
            Err(EmissionFailure.TooLarge(supportClassFullMessage(full)))
        }
    }

    private fun writeTypeClasses(
        context: ClassTypeContext,
        module: Module,
        types: TypePlan,
    ): StagedCode<Nothing> {

        val staged = StagedJvmOutput()
        val declarationClasses = declarationsLowerer.lower(types.declarations.calls, context.names, staged)
        structGroupsLowerer.lower(context, staged)
        constantsLowerer.lower(context, module, staged)
        val data = types.declarations.data
        val resources = if (data != null) listOf(StagedResource(dataResource(context.entryPath), data)) else emptyList()

        return StagedCode(generated = declarationClasses, classes = staged.classes, resources = resources)
    }

    private fun sealModule(
        context: ClassModuleContext,
        typeClasses: StagedCode<Nothing>,
        outcomes: FunctionOutcomes<Nothing>,
        source: SourceFacts,
    ): SealedModule {

        val structCount = structGroups(context.structLanes).size
        val constantsCount = if (context.constants.needed) 1 else 0
        val declareCount = typeClasses.classes.size - structCount - constantsCount
        val declareClasses = typeClasses.classes.subList(0, declareCount)
        val structClasses = typeClasses.classes.subList(declareCount, declareCount + structCount)
        val constantsClasses = typeClasses.classes.subList(declareCount + structCount, typeClasses.classes.size)

        val staged = StagedJvmOutput()
        val inventory = ClassInventory(staged)
        for (unit in outcomes.units) {
            unit.code.classes.forEach { generated -> inventory.classFile(generated.internalName, generated.bytes) }
        }

        outcomes.signatures.classes.forEach { signature -> inventory.classFile(signature.internalName, signature.bytes) }

        val entries = ArrayList<InstalledEntry>()
        for (group in context.plan.entries.groups) {
            val members = group.members
            val entry = entriesClassDescriptor(context.entryPath, group.number)
            members.forEachIndexed { id, function -> entries += InstalledEntry(function, entry, if (members.size == 1) -1 else id) }
        }
        outcomes.entries.forEach { staged -> staged.classes.forEach { entryClass -> inventory.classFile(entryClass.internalName, entryClass.bytes) } }
        entries.sortBy { entry -> entry.function }

        constantsClasses.forEach { constants -> inventory.classFile(constants.internalName, constants.bytes) }
        bindingLowerer.lower(context, outcomes.facts.used, inventory)
        typeClasses.resources.forEach { resource -> inventory.resource(resource.path) { stream -> stream.write(resource.bytes) } }
        declareClasses.forEach { declare -> inventory.classFile(declare.internalName, declare.bytes) }
        val declarationClasses = typeClasses.generated
        if (context.options.stacktraces) {
            val sites = context.batches.flatten().associate { function ->
                val index = function.index.index
                val functionSites = source.trapSites[index] ?: FunctionTrapSites(IntArray(0), IntArray(0))
                index to functionSites.withChunkStarts(outcomes.chunkStarts(index))
            }
            inventory.resource(trapSitesResource(context.entryPath)) { stream -> writeTrapSites(stream, sites) }
        }
        val moduleDescriptor = context.names.module()
        moduleClassLowerer.lower(context, moduleDescriptor, declarationClasses, entries, structClasses, structsLowerer, inventory)

        return SealedModule(
            moduleClass = internalName(moduleDescriptor).replace('/', '.'),
            classes = inventory.classNames.toList(),
            classFiles = staged.classes,
            dexFiles = emptyList(),
            resources = staged.resources,
        )
    }
}

private fun supportClassFullMessage(full: KlaasClassFullException): String {
    return "a generated support class does not fit in one JVM class: ${full.message}"
}

private class StagedJvmOutput : JvmOutput {

    val classes = ArrayList<StagedClass>()

    val resources = ArrayList<StagedResource>()

    override fun classFile(
        internalName: String,
        bytes: ByteArray,
    ) {
        classes += StagedClass(internalName, bytes)
    }

    override fun <T> resource(
        path: String,
        write: (OutputStream) -> T,
    ): T {

        val buffer = ByteArrayOutputStream()
        val result = write(buffer)
        resources += StagedResource(path, buffer.toByteArray())

        return result
    }
}
