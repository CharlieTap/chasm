package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.FrameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable

internal class SlotKindFlows(
    private val function: CirFunction,
    private val table: InstructionTable,
    private val frame: FrameFacts,
    private val edges: EdgeTransfers,
    usesExceptions: Boolean,
    private val analyzer: SlotKindAnalyzer,
) {

    private val restoredSlots = BooleanArray(frame.frameSlots) { true }

    private val freshSlots = if (usesExceptions || frame.firstTemporary >= frame.frameSlots) {
        restoredSlots
    } else {
        BooleanArray(frame.frameSlots) { slot -> slot < frame.firstTemporary }
    }

    private val restored: SlotKindFlow by lazy(LazyThreadSafetyMode.NONE) {
        analyzer.analyze(function, table, frame, restoredSlots, edges)
    }

    private val fresh: SlotKindFlow by lazy(LazyThreadSafetyMode.NONE) {
        if (freshSlots === restoredSlots) restored else analyzer.analyze(function, table, frame, freshSlots, edges)
    }

    fun flow(entry: FrameEntry): SlotKindFlow {
        return when (entry) {
            FrameEntry.Fresh -> fresh
            FrameEntry.Restored -> restored
        }
    }

    fun initialised(entry: FrameEntry): BooleanArray {
        return when (entry) {
            FrameEntry.Fresh -> freshSlots
            FrameEntry.Restored -> restoredSlots
        }
    }
}
