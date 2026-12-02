package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionForms
import io.github.charlietap.chasm.compiler.backend.analysis.frameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.instructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.isLeaf

@InternalChasmApi
class FunctionPlanner(
    private val spaces: ModuleIndexSpaces,
    private val usesExceptions: Boolean,
    private val memoryMode: MemoryMode,
    private val slotKinds: SlotKindAnalyzer,
    private val callPlanner: CallPlanner,
    private val catchPlanner: CatchPlanner,
    private val memoryAccessPlanner: MemoryAccessPlanner,
    private val aggregatePlanner: AggregatePlanner,
    private val edgeTransfersBuilder: EdgeTransfersBuilder,
    private val livenessSolver: LivenessSolver,
    private val sizeEstimator: SizeEstimator,
    private val workspace: FunctionWorkspace,
) {

    fun plan(function: CirFunction): FunctionPlan {

        val forms = InstructionForms(function, spaces, workspace.forms)
        val frame = frameFacts(forms)
        val table = instructionTable(forms, workspace.table, objectReferences = true)
        val edges = edgeTransfersBuilder.build(function, table)

        return FunctionPlan(
            function = function,
            table = table,
            frame = frame,
            signature = spaces.functionType(function.type),
            memory = memoryMode(function, table),
            isLeaf = function.isLeaf(),
            edges = edges,
            calls = callPlanner.plan(function, table, workspace.calls),
            catches = catchPlanner.plan(function, table, edges),
            kindFlows = SlotKindFlows(function, table, frame, edges, usesExceptions, slotKinds),
            livenessSolver = livenessSolver,
            memoryAccessPlanner = memoryAccessPlanner,
            aggregatePlanner = aggregatePlanner,
            boundsChecks = workspace.boundsChecks,
            sizeEstimator = sizeEstimator,
        )
    }

    private fun memoryMode(
        function: CirFunction,
        table: InstructionTable,
    ): MemoryMode {

        val reads = spaces.memoryCount == 1 && table.accesses.usesMemory(0, function.instructions.size, 0)

        return if (reads) memoryMode else MemoryMode.Helper
    }
}
