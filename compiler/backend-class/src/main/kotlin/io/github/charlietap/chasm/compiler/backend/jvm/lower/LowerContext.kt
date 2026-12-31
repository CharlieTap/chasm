package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.returnDescriptor
import io.github.charlietap.chasm.compiler.backend.abi.takesArgumentArray
import io.github.charlietap.chasm.compiler.backend.abi.takesReferenceArray
import io.github.charlietap.chasm.compiler.backend.abi.valueDescriptor
import io.github.charlietap.chasm.compiler.backend.analysis.FrameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionForms
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.LanePlan
import io.github.charlietap.chasm.compiler.backend.function.LanePlanner
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.jvm.ClassModuleContext
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionName
import io.github.charlietap.chasm.compiler.backend.jvm.binding.FunctionConstants
import io.github.charlietap.chasm.compiler.backend.jvm.binding.LongsField
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.klaas.IntPatch
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LabelTable

internal inline fun labelTable(
    size: Int,
    label: (Int) -> Label,
): LabelTable {
    val table = LabelTable()
    for (index in 0 until size) {
        table.add(label(index))
    }
    return table
}

internal class Unsupported(
    reason: String,
) : Exception(reason)

internal class FunctionFacts(
    val module: ClassModuleContext,
    val plan: FunctionPlan,
    owner: String,
) {
    val lanes: LanePlan = LanePlanner().plan(plan)

    val constants = FunctionConstants(functionName(plan.function.index.index), owner)

    val parameterDescriptors = plan.frame.type.parameters.map { parameter -> valueDescriptor(parameter, OBJECT_TYPE) }

    val argumentArray = takesArgumentArray(plan.frame.type)

    val referenceArray = takesReferenceArray(plan.frame.type, OBJECT_TYPE)

    val resultDescriptor = returnDescriptor(plan.frame.type, OBJECT_TYPE)
}

internal class LowerContext(
    val facts: FunctionFacts,
    val slotKinds: LocalKinds,
    val locals: Locals,
    val emit: Emitter,
    val owner: String,
    val constants: FunctionConstants,
    val chunk: Chunk? = null,
    val positionSizes: IntArray? = null,
) {
    val module: ClassModuleContext = facts.module

    val emittedSize: Int get() = module.options.sizeCounter.total(emit.codeBytes, emit.dexUnits)

    val boundFields = LinkedHashMap<Int, BoundField>()

    val bindingFields = HashMap<Int, RuntimeField>()

    val longsFields = LinkedHashMap<String, LongsField>()
    val function: CirFunction = facts.plan.function
    val frame: FrameFacts = facts.plan.frame
    val slotKindFlow: SlotKindFlow = facts.plan.kinds(FrameEntry.Restored)
    val declarations: ModuleIndexSpaces = module.declarations
    val forms: InstructionForms = facts.plan.table.forms
    val type: CanonicalFunctionType = frame.type
    val parameterCount = type.parameters.size
    val resultCount = type.results.size
    val parameterDescriptors: List<String> = facts.parameterDescriptors

    val argumentArray: Boolean = facts.argumentArray

    val referenceArray: Boolean = facts.referenceArray

    val resultDescriptor: String = facts.resultDescriptor

    var position = PROLOGUE
        private set

    var fusedPart = 0
        private set

    var stackChargeCount = 0
        private set

    var stackCharges = LongArray(STACK_CHARGES)
        private set

    var stackChargeCosts = IntArray(STACK_CHARGES)
        private set

    fun addStackCharge(
        patch: IntPatch,
        cost: Int,
    ) {
        if (stackChargeCount == stackCharges.size) {
            stackCharges = stackCharges.copyOf(stackChargeCount * 2)
            stackChargeCosts = stackChargeCosts.copyOf(stackChargeCount * 2)
        }
        stackCharges[stackChargeCount] = patch.handle
        stackChargeCosts[stackChargeCount] = cost
        stackChargeCount++
    }

    fun enterPrologue() {
        position = PROLOGUE
        fusedPart = 0
        emit.enterSiteScope(SiteRecorder.NO_POSITION)
    }

    fun enterInstruction(position: Int) {
        this.position = position
        fusedPart = 0
        emit.enterSiteScope(position)
    }

    fun enterFusedPart(fusedPart: Int) {
        this.fusedPart = fusedPart
        emit.enterSiteScope(position, fusedPart)
    }

    private val firstPosition = chunk?.start ?: 0

    private val labels = LabelTable().apply { resize((chunk?.end ?: function.instructions.size) - firstPosition + 1) }

    val outOfLine = ArrayList<() -> Unit>()

    val sharedTrapLabels = HashMap<MethodRef, Label>()

    val matchers = HashMap<Int, Label>()
    val matcherOrder = ArrayList<Int>()
    var propagationLabel: Label? = null

    fun regionAt(
        position: Int,
    ): Int = if (position < 0) -1 else facts.plan.regionAt(position)

    fun label(
        position: Int,
    ): Label {
        val chunk = chunk ?: return placement(position)
        return if (position in chunk) placement(position) else chunk.exit(position)
    }

    fun label(
        position: InstructionIndex,
    ): Label = label(position.index)

    fun placement(
        position: Int,
    ): Label {
        return placement(position, hasLabel(position))
    }

    fun placement(
        position: Int,
        labelled: Boolean,
    ): Label {
        val index = position - firstPosition
        if (labelled) {
            return labels[index]
        }
        val label = emit.label()
        labels[index] = label
        return label
    }

    val bodyEnd: Label get() = placement(function.instructions.size)

    fun hasLabel(position: Int): Boolean {
        return position - firstPosition in labels
    }

    companion object {
        const val PROLOGUE = -1
        private const val STACK_CHARGES = 4
    }
}
