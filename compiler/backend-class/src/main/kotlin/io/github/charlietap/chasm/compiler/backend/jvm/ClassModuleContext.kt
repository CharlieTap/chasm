package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSettings
import io.github.charlietap.chasm.compiler.backend.abi.internalName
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
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.SOURCE_FILE
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionMethod
import io.github.charlietap.chasm.compiler.backend.jvm.binding.ClassConstants
import io.github.charlietap.chasm.compiler.backend.jvm.binding.LongsField
import io.github.charlietap.chasm.compiler.backend.module.ClassPlan
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.type.DefinedType
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

internal class ClassModuleContext(
    val plan: ModulePlan,
    val options: JvmOptions,
    val profile: TargetProfile,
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
    val settings = ModuleSettings(options.runtime, options.target, UNPINNED_OFFSET, mapsFaults = false)
    val constants: ConstantExpressions = plan.types.constants
    val rttTests: RttTests = plan.types.rttTests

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

    fun methodsClass(
        owner: String,
        public: Boolean,
        methods: List<GeneratedMethod>,
    ): ByteArray = ClassWriter(ClassWriter.COMPUTE_MAXS).apply {
        val access = (if (public) Opcodes.ACC_PUBLIC else 0) or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER
        visit(CLASS_FILE_VERSION, access, internalName(owner), null, OBJECT, null)
        if (options.stacktraces) visitSource(SOURCE_FILE, null)
        ClassConstants(owner, methods.flatMap(GeneratedMethod::longsFields).distinctBy(LongsField::name)).declare(this)
        methods.forEach { method -> method.node.accept(this) }
        visitEnd()
    }.toByteArray()

    companion object {
        const val OBJECT = "java/lang/Object"
    }
}

internal fun classModuleContext(
    module: Module,
    code: CirModule,
    declarations: ModuleDeclarations,
    options: JvmOptions,
): ClassModuleContext {

    val backend = ClassBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = backend.typePlanner().plan(module, declarations, spaces, referenceTests)
    val plan = backend.linkPlanner().link(types, code, summaries)

    return backend.context(plan)
}
