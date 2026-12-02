package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces

@InternalChasmApi
class CatchPlans internal constructor(
    private val localHandlers: IntArray,
) {

    fun localHandler(position: Int): Int {
        return if (localHandlers.isEmpty()) NO_HANDLER else localHandlers[position]
    }

    companion object {
        const val NO_HANDLER = -1
    }
}

@InternalChasmApi
class CatchPlanner(
    private val spaces: ModuleIndexSpaces,
) {

    fun plan(
        function: CirFunction,
        table: InstructionTable,
        edges: EdgeTransfers,
    ): CatchPlans {

        if (edges.handlers.isEmpty()) {
            return NO_CATCHES
        }

        val instructions = function.instructions
        val localHandlers = IntArray(instructions.size) { CatchPlans.NO_HANDLER }
        for (position in instructions.indices) {
            val instruction = instructions[position]
            if (instruction is ControlInstruction.Throw) {
                localHandlers[position] = localHandler(edges, table.innermostRegion(position), instruction)
            }
        }

        return CatchPlans(localHandlers)
    }

    private fun localHandler(
        edges: EdgeTransfers,
        innermost: Int,
        instruction: ControlInstruction.Throw,
    ): Int {

        val thrown = instruction.exceptionTag
        var region = innermost
        while (region >= 0) {
            for (index in edges.firstHandler[region] until edges.firstHandler[region + 1]) {
                val tag = edges.handlers[index].tag ?: return index
                if (tag.index == thrown.index) {
                    return index
                }
                if (spaces.isImported(tag) && spaces.isImported(thrown)) {
                    return CatchPlans.NO_HANDLER
                }
            }
            region = edges.parents[region]
        }

        return CatchPlans.NO_HANDLER
    }
}

private val NO_CATCHES = CatchPlans(IntArray(0))
