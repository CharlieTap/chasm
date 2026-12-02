package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChunkFramePlannerTest {

    private val shaper = ShapeFixture("shaper")

    private val handlers = ShapeFixture("edge_transfers")

    @Test
    fun `exits are the jump targets outside the chunk and the fallthrough past its end`() {

        val plan = shaper.plan()
        val loopEdge = backEdge(plan)
        val frame = shaper.frames(methodLimits()).frame(plan, loopEdge.second + 1, loopEdge.first + 1, intArrayOf(loopEdge.second + 1))

        assertTrue(loopEdge.second in frame.exits, frame.exits.toList().toString())
        assertTrue(loopEdge.first + 1 in frame.exits, frame.exits.toList().toString())
        assertFalse(frame.leavesAnywhere)
        assertFalse(frame.protects)
        assertFalse(frame.usesMemory)
    }

    @Test
    fun `a slot written in the chunk and live into an exit is spilled and every reload is held`() {

        val plan = shaper.plan()
        val loopEdge = backEdge(plan)
        val start = loopEdge.second + 1
        val frame = shaper.frames(methodLimits()).frame(plan, start, loopEdge.first + 1, intArrayOf(start))

        assertTrue(frame.spills.any { spilled -> spilled })
        frame.reloads.forEachIndexed { slot, reloaded -> assertTrue(!reloaded || frame.held[slot].toInt() != 0, "slot $slot") }
        frame.spills.forEachIndexed { slot, spilled -> assertTrue(!spilled || frame.held[slot].toInt() != 0, "slot $slot") }
    }

    @Test
    fun `a payload slot delivered in this chunk and read only later is held and spilled here`() {

        val plan = handlers.planner().plan(handlers.code.functions[REFERENCED])
        val handler = plan.edges.handlers.first { edge -> edge.payloadSlots.isNotEmpty() }
        val frame = handlers.frames(methodLimits()).frame(plan, 0, handler.target, intArrayOf(0))

        assertTrue(handler.target in frame.exits)
        assertTrue(frame.protects)
        handler.payloadSlots.forEachIndexed { field, slot ->
            val kinds = plan.kinds(FrameEntry.Restored)
            assertEquals(kinds.homes(slot, handler.payloadKinds[field]), frame.held[slot].toInt() and kinds.homes(slot, handler.payloadKinds[field]))
        }
        if (handler.carriesException) {
            assertEquals(SlotKindFlow.homeBit(SlotKindFlow.OBJECT), frame.held[handler.referenceSlot].toInt() and SlotKindFlow.homeBit(SlotKindFlow.OBJECT))
        }
        assertTrue(handler.payloadSlots.any { slot -> frame.spills[slot] })
    }

    @Test
    fun `resources are the census of the chunk's own positions`() {

        val plan = shaper.plan()
        val whole = shaper.frames(methodLimits()).frame(plan, 0, plan.function.instructions.size, intArrayOf(0))

        assertContentEquals(IntArray(0), whole.resources)
    }

    private fun backEdge(plan: FunctionPlan): Pair<Int, Int> {

        val jumps = plan.table.jumps
        for (source in 0 until plan.function.instructions.size) {
            for (edge in jumps.start[source] until jumps.end(source)) {
                if (jumps.targets[edge] <= source) {
                    return source to jumps.targets[edge]
                }
            }
        }

        error("no back edge")
    }

    private companion object {
        const val REFERENCED = 2
    }
}
