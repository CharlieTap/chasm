package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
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
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.jvm.ClassModuleContext
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionName
import io.github.charlietap.chasm.compiler.backend.jvm.binding.FunctionConstants
import io.github.charlietap.chasm.compiler.backend.jvm.binding.LongsField
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.type.FunctionType
import org.objectweb.asm.Label
import org.objectweb.asm.tree.AbstractInsnNode

internal class Unsupported(
    reason: String,
) : Exception(reason)

internal class FunctionFacts(
    val module: ClassModuleContext,
    val plan: FunctionPlan,
) {
    val lanes: LanePlan = LanePlanner().plan(plan)

    val constants = FunctionConstants(functionName(plan.function.index.index))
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
    val module: ClassModuleContext get() = facts.module

    val emittedSize: Int get() = module.options.sizeCounter.total(emit.size.bytes, emit.size.dexUnits)

    val boundFields = LinkedHashMap<Int, BoundField>()

    val longsFields = LinkedHashMap<String, LongsField>()
    val function: CirFunction get() = facts.plan.function
    val frame: FrameFacts get() = facts.plan.frame
    val slotKindFlow: SlotKindFlow get() = facts.plan.kinds(FrameEntry.Restored)
    val declarations: ModuleIndexSpaces get() = module.declarations
    val forms: InstructionForms get() = facts.plan.table.forms
    val type: FunctionType get() = frame.type
    val parameterCount = type.params.types.size
    val resultCount = type.results.types.size
    val parameterDescriptors = type.params.types.map { parameter -> valueDescriptor(parameter, OBJECT_TYPE) }

    val argumentArray = takesArgumentArray(type)

    val referenceArray = takesReferenceArray(type, OBJECT_TYPE)

    val resultDescriptor = returnDescriptor(type, OBJECT_TYPE)

    var position = PROLOGUE
        private set

    val scratchMarker = Label()

    val stackCharges = ArrayList<Pair<AbstractInsnNode, Int>>()

    fun enterPrologue() {
        position = PROLOGUE
    }

    fun enterInstruction(position: Int) {
        this.position = position
    }

    private val firstPosition = chunk?.start ?: 0

    private val labels = arrayOfNulls<Label>((chunk?.end ?: function.instructions.size) - firstPosition + 1)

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
        val index = position - firstPosition
        return labels[index] ?: Label().also { label -> labels[index] = label }
    }

    val bodyEnd: Label get() = placement(function.instructions.size)

    fun hasLabel(position: Int): Boolean {
        return labels[position - firstPosition] != null
    }

    fun markSite(
        position: Int,
        label: Label,
    ) {
        if (!module.options.stacktraces || position < 0) return
        val line = position - firstPosition + 1
        // Past the largest line number the code is marked unknown rather than keeping the previous mark.
        emit.line(if (line <= MAX_LINE) line else UNKNOWN_LINE, label)
    }

    companion object {
        const val PROLOGUE = -1
        private const val MAX_LINE = 0xFFFF
        private const val UNKNOWN_LINE = 0
    }
}
