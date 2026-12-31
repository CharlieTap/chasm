package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.BoundsCheckStorage
import io.github.charlietap.chasm.compiler.backend.analysis.FrameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.type.table.CanonicalFunctionType

@InternalChasmApi
enum class FrameEntry {
    Fresh,
    Restored,
}

@InternalChasmApi
class FunctionPlan internal constructor(
    val function: CirFunction,
    val table: InstructionTable,
    val frame: FrameFacts,
    val signature: CanonicalFunctionType,
    val memory: MemoryMode,
    val isLeaf: Boolean,
    val edges: EdgeTransfers,
    val calls: CallPlans,
    val catches: CatchPlans,
    private val kindFlows: SlotKindFlows,
    private val memoryAccessPlanner: MemoryAccessPlanner,
    private val aggregatePlanner: AggregatePlanner,
    private val boundsChecks: BoundsCheckStorage,
    private val livenessSolver: LivenessSolver,
    private val sizeEstimator: SizeEstimator,
) {

    val estimate: SizeEstimate by lazy(LazyThreadSafetyMode.NONE) { sizeEstimator.estimate(this) }

    val accesses: MemoryAccessPlans by lazy(LazyThreadSafetyMode.NONE) { memoryAccessPlanner.plan(function, table, memory, boundsChecks) }

    val aggregates: AggregatePlans by lazy(LazyThreadSafetyMode.NONE) { aggregatePlanner.plan(function, table, frame.frameSlots) }

    private val slotUses: SlotUses by lazy(LazyThreadSafetyMode.NONE) { slotUses(this) }

    private val livenessGraph: LivenessGraph by lazy(LazyThreadSafetyMode.NONE) { livenessGraph(table, function, frame.frameSlots, edges) }

    private val solvedLiveness: SlotLiveness? by lazy(LazyThreadSafetyMode.NONE) {
        if (livenessSolver.solves(function.instructions.size, frame.frameSlots)) livenessSolver.solve(livenessGraph) else null
    }

    fun uses(): SlotUses {
        return slotUses
    }

    fun prepareForSharing() {
        table.forms.prepareForSharing()
        table.blocks
        estimate
        accesses
        aggregates.prepareForSharing()
        slotUses
        livenessGraph
        solvedLiveness
        kindFlows.flow(FrameEntry.Restored)
    }

    fun liveness(): SlotLiveness? {
        return solvedLiveness
    }

    internal fun liveWithin(
        start: Int,
        end: Int,
        exits: ExitSlots,
    ): SlotLiveness {
        return liveWithin(livenessGraph, start, end, exits)
    }

    fun kinds(entry: FrameEntry): SlotKindFlow {
        return kindFlows.flow(entry)
    }

    fun initialised(entry: FrameEntry): BooleanArray {
        return kindFlows.initialised(entry)
    }

    fun regionAt(position: Int): Int {
        return table.innermostRegion(position)
    }
}
