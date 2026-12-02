package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.cir.MemoryIndex
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.dex.abi.DexReferences
import io.github.charlietap.chasm.compiler.backend.dex.abi.FunctionSignature
import io.github.charlietap.chasm.compiler.backend.dex.abi.Invocation
import io.github.charlietap.chasm.compiler.backend.dex.abi.SOURCE_FILE
import io.github.charlietap.chasm.compiler.backend.dex.abi.bindingField
import io.github.charlietap.chasm.compiler.backend.dex.abi.bindingPartField
import io.github.charlietap.chasm.compiler.backend.dex.analysis.CostFamilies
import io.github.charlietap.chasm.compiler.backend.dex.analysis.DexSizeEstimator
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionAnalysis
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionFacts
import io.github.charlietap.chasm.compiler.backend.dex.analysis.analyzeFunction
import io.github.charlietap.chasm.compiler.backend.dex.analysis.functionFacts
import io.github.charlietap.chasm.compiler.backend.dex.binding.BatchConstants
import io.github.charlietap.chasm.compiler.backend.function.AggregatePlanner
import io.github.charlietap.chasm.compiler.backend.function.CallPlanner
import io.github.charlietap.chasm.compiler.backend.function.CatchPlanner
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.EdgeTransfersBuilder
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.LanePlanner
import io.github.charlietap.chasm.compiler.backend.function.LivenessSolver
import io.github.charlietap.chasm.compiler.backend.function.MAX_LIVENESS_WORDS
import io.github.charlietap.chasm.compiler.backend.function.MemoryAccessPlanner
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.DexField
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexType
import io.github.charlietap.dexter.Dexter

internal class DexWorkerState(
    val context: DexModuleContext,
) {

    constructor(
        module: Module,
        code: CirModule,
        options: DexOptions,
        declarations: ModuleDeclarations,
    ) : this(dexModuleContext(module, code, options, declarations))

    val plan: ModulePlan get() = context.plan
    val options: DexOptions get() = context.options
    val declarations: ModuleIndexSpaces get() = context.spaces
    val effects: CallEffects get() = plan.effects
    val binding: BindingPlan get() = plan.binding
    val referenceDescriptor: String get() = context.referenceDescriptor
    val storagePlans: StoragePlans get() = plan.types.storage
    val structSizes: StructSizes get() = plan.types.sizes
    val gcHeapLimit: Long? get() = context.gcHeapLimit
    val rttTests: RttTests get() = plan.types.rttTests
    val referenceTests: ReferenceTests get() = plan.types.referenceTests
    val inlineMemory: MemoryIndex? get() = context.inlineMemory
    val batches: List<List<CirFunction>> get() = context.batches
    val profile: TargetProfile get() = context.profile

    val references = DexReferences()
    val costFamilies = CostFamilies()
    val constants = BatchConstants()
    val workspace = LoweringWorkspace()
    val lanePlanner = LanePlanner()
    val scratchDexter: Dexter by lazy(LazyThreadSafetyMode.NONE) { context.dexters.create() }
    val summarizer = FunctionSummarizer(context.spaces, plan.types.referenceTests)
    val functionPlanner = FunctionPlanner(
        spaces = context.spaces,
        usesExceptions = plan.effects.usesExceptions,
        memoryMode = context.profile.memory,
        slotKinds = DataflowSlotKindAnalyzer(),
        callPlanner = CallPlanner(context.spaces, plan.effects, plan.signatures.ids, context.profile.elidesDeadRefresh),
        catchPlanner = CatchPlanner(context.spaces),
        memoryAccessPlanner = MemoryAccessPlanner(context.spaces),
        aggregatePlanner = AggregatePlanner(),
        edgeTransfersBuilder = EdgeTransfersBuilder(context.spaces),
        livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
        sizeEstimator = DexSizeEstimator(this),
        workspace = workspace.function,
    )
    var emissionFacts = EmissionFacts(plan.binding.fieldCount)
        private set
    private val boundFields = arrayOfNulls<BoundField>(plan.binding.fieldCount)
    private val boundDexFields = arrayOfNulls<DexField>(plan.binding.fieldCount)
    private val partFields = arrayOfNulls<DexField>(plan.binding.partCount)
    private var analysedPlan: FunctionPlan? = null
    private var analysedFacts: FunctionFacts? = null
    private val analyses = arrayOfNulls<FunctionAnalysis>(MemoryMode.entries.size)

    fun newEmissionFacts(): EmissionFacts {
        return EmissionFacts(plan.binding.fieldCount)
    }

    fun <T> recordingFacts(
        facts: EmissionFacts,
        lowering: () -> T,
    ): T {
        val previous = emissionFacts
        emissionFacts = facts
        try {
            return lowering()
        } finally {
            emissionFacts = previous
        }
    }

    fun forgetAnalysis() {
        analysedPlan = null
        analysedFacts = null
        analyses.fill(null)
    }

    fun functionAnalysis(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): FunctionAnalysis {

        val facts = analysedFacts?.takeIf { analysedPlan === plan } ?: functionFacts(this, plan).also { facts ->
            analysedPlan = plan
            analysedFacts = facts
            analyses.fill(null)
        }

        return analyses[memory.ordinal] ?: analyzeFunction(this, plan.function, facts, memory).also { analysis -> analyses[memory.ordinal] = analysis }
    }

    fun bound(resource: Resource): BoundField {

        val ordinal = plan.binding.ordinal(resource)
        val field = boundFields[ordinal] ?: plan.binding.field(resource).also { field -> boundFields[ordinal] = field }
        emissionFacts.use(field)

        return field
    }

    fun boundField(field: BoundField): DexField {
        return boundDexFields[field.ordinal] ?: bindingField(context.names, field).also { dexField -> boundDexFields[field.ordinal] = dexField }
    }

    fun partField(part: Int): DexField {
        return partFields[part] ?: bindingPartField(context.names, part).also { dexField -> partFields[part] = dexField }
    }

    fun functionSignature(index: TypeIndex): FunctionSignature {
        return context.functionSignature(index)
    }

    fun codeClass(index: FunctionIndex): String {
        return plan.classes.codeClass(index)
    }

    fun functionMethod(index: FunctionIndex): MethodRef {
        return plan.classes.method(index)
    }

    fun functionInvocation(index: FunctionIndex): Invocation {
        return context.functionInvocation(index)
    }

    fun codeClassBuilder(
        file: DexFile,
        owner: String,
    ): ClassBuilder {
        return file.addClass(ClassType(owner), DexType.Object, sourceFile = if (options.stacktraces) SOURCE_FILE else null)
    }
}
