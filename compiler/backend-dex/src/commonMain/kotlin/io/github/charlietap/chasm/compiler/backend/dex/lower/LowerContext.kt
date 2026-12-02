package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionForms
import io.github.charlietap.chasm.compiler.backend.dex.DexWorkerState
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionAnalysis
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionFacts
import io.github.charlietap.chasm.compiler.backend.dex.binding.BatchConstants
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.dexter.Label
import io.github.charlietap.dexter.Labels

internal abstract class LoweringRejection(
    message: String,
) : Exception(message)

internal class Unsupported(
    reason: String,
) : LoweringRejection(reason)

internal class LowerContext(
    val worker: DexWorkerState,
    val function: CirFunction,
    val analysis: FunctionAnalysis,
    val registers: Registers,
    homes: RegisterHomes?,
    val emit: Emitter,
    val chunk: Chunk? = null,
    val counter: UnitCounter? = null,
    val owner: String = worker.codeClass(function.index),
    val constants: BatchConstants = worker.constants,
) {
    val declarations: ModuleIndexSpaces get() = worker.declarations
    val facts: FunctionFacts get() = analysis.facts
    val forms: InstructionForms get() = facts.plan.table.forms
    val type: FunctionType get() = facts.plan.frame.type
    val frameSlots: Int get() = facts.plan.frame.frameSlots
    val parameterCount = type.params.types.size
    val resultCount = type.results.types.size

    val parameterDescriptors: List<String> get() = facts.signature.parameterDescriptors
    val parameterOffsets: IntArray get() = facts.signature.parameterOffsets

    val argumentArray: Boolean get() = facts.signature.argumentArray

    val resultDescriptor: String get() = facts.signature.resultDescriptor

    val kinds = SlotKindCursor(homes, facts.plan.frame.frameSlots)

    val position: Int get() = kinds.position

    fun enterPrologue() {
        kinds.moveTo(SlotKindCursor.PROLOGUE)
    }

    fun enterInstruction(position: Int): Boolean {
        return kinds.moveTo(position)
    }

    inline fun at(
        origin: Int,
        block: () -> Unit,
    ) {
        kinds.moveTo(origin)
        block()
    }

    fun regionAt(position: Int): Int {
        return if (position < 0) -1 else facts.plan.table.innermostRegion(position)
    }

    val cachedConstantIndex: Map<Resource, Int> get() = analysis.cachedConstantIndex

    var cachesLoaded = false

    val sharedTrapLabels = HashMap<MethodRef, Label>()

    var propagates = false

    val matchers = HashSet<Int>()

    val matcherOrder = ArrayList<Int>()

    val outOfLine = ArrayList<() -> Unit>()

    val spillLabel = emit.freshLabel()

    val chunkEndLabel = emit.freshLabel()

    val propagationLabel = emit.freshLabel()

    val matcherLabels = emit.labels(function.exceptions?.regions?.size ?: 0)

    private val firstPosition = chunk?.start ?: 0

    private var positionLabels: Labels? = null

    private val exitLabels = HashMap<Int, Label>()

    val bodyEnd: Label get() = label(function.instructions.size)

    fun label(position: Int): Label {

        val chunk = chunk
        if (chunk != null && position !in chunk && !(position == chunk.end && position == function.instructions.size)) {
            chunk.exits += position
            return exitLabel(position)
        }

        var labels = positionLabels
        if (labels == null) {
            labels = emit.labels((chunk?.end ?: function.instructions.size) - firstPosition + 1)
            positionLabels = labels
        }

        return labels[position - firstPosition]
    }

    fun line(
        position: Int,
    ): Int = position + 1 - (chunk?.start ?: 0)

    fun exitLabel(position: Int): Label {
        return exitLabels.getOrPut(position) { emit.freshLabel() }
    }

    fun label(
        position: InstructionIndex,
    ) = label(position.index)
}
