package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSettings
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.function.AggregatePlanner
import io.github.charlietap.chasm.compiler.backend.function.CallPlanner
import io.github.charlietap.chasm.compiler.backend.function.CatchPlanner
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.EdgeTransfersBuilder
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.LivenessSolver
import io.github.charlietap.chasm.compiler.backend.function.MAX_LIVENESS_WORDS
import io.github.charlietap.chasm.compiler.backend.function.MemoryAccessPlanner
import io.github.charlietap.chasm.compiler.backend.function.ZeroSizeEstimator
import io.github.charlietap.chasm.compiler.backend.jvm.abi.SOURCE_FILE
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingPartField
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionMethod
import io.github.charlietap.chasm.compiler.backend.module.ClassPlan
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.Klaas

internal class ClassModuleContext(
    val plan: ModulePlan,
    val options: JvmOptions,
    val profile: TargetProfile,
    val klaases: KlaasFactory,
) {
    val entryPath = options.entryClass.replace('.', '/')
    val names = GeneratedClassNames(entryPath)
    val bindingType = bindingClassDescriptor(entryPath)
    val declarations: ModuleIndexSpaces = plan.types.spaces
    val referenceTests: ReferenceTests = plan.types.referenceTests
    val effects: CallEffects = plan.effects

    val definedTypes: List<DefinedType> = declarations.definedTypes
    val storagePlans: StoragePlans = plan.types.storage
    val structSizes: StructSizes = plan.types.sizes
    val gcHeapLimit: Long? = options.runtime.limits.memory.gcHeap?.value
    val structLanes: StructLanes = plan.types.lanes
    val constants: ConstantExpressions = plan.types.constants
    val rttTests: RttTests = plan.types.rttTests
    val bindingClasses: List<String> = List(plan.binding.partCount) { part -> names.binding(part) }
    val bindingParts: List<RuntimeField> = List(plan.binding.partCount) { part -> RuntimeField(bindingType, bindingPartField(part), bindingClasses[part]) }

    fun settings(trapSitesStamp: Long): ModuleSettings {
        return ModuleSettings(options.runtime, options.target, UNPINNED_OFFSET, mapsFaults = false, trapSitesStamp)
    }

    fun functionPlanner(workspace: FunctionWorkspace): FunctionPlanner {
        return FunctionPlanner(
            spaces = declarations,
            usesExceptions = effects.usesExceptions,
            memoryMode = profile.memory,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = CallPlanner(declarations, effects, plan.signatures.ids, profile.elidesDeadRefresh),
            catchPlanner = CatchPlanner(declarations),
            memoryAccessPlanner = MemoryAccessPlanner(declarations),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(declarations),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = workspace,
        )
    }

    val classes: ClassPlan = plan.classes

    val batches: List<List<CirFunction>> = classes.batches

    fun functionMethod(
        index: FunctionIndex,
    ): MethodRef = classes.method(index)

    fun beginMethodsClass(
        klaas: Klaas,
        symbols: ClassSymbols,
        owner: String,
        access: ClassAccess,
    ): ClassBuilder {
        return klaas.beginClass(
            symbols.classType(owner),
            access = access,
            sourceFile = if (options.stacktraces) SOURCE_FILE else null,
        )
    }

    companion object {
        const val OBJECT = "java/lang/Object"
        val OBJECT_CONSTRUCTOR = MethodRef("L$OBJECT;", "<init>", emptyList(), "V")
    }
}

internal fun classModuleContext(
    module: Module,
    code: CirModule,
    declarations: ModuleDeclarations,
    options: JvmOptions,
    processors: Int,
): ClassModuleContext {

    val backend = ClassBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = backend.typePlanner().plan(module, declarations, spaces, referenceTests)
    val plan = backend.linkPlanner(processors).link(types, code, summaries)

    return backend.context(plan)
}
