package io.github.charlietap.chasm.compiler.backend.shape

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChunkPathsTest {

    private val fixture = ShapeFixture("switch_loops")

    private val plan = fixture.planner().plan(fixture.code.functions[RUN])

    @Test
    fun `cases reached only inside one chunk are not entries`() {
        assertEquals(listOf(0), chunks(split = plan.function.instructions.size).single().entries.toList())
    }

    @Test
    fun `exits of one chunk can save different slots`() {

        val paths = chunks(split = WIDE_SPLIT).map { chunk -> chunk.frame.paths.first() }

        assertTrue(paths.any { path -> path.saves.values.distinct().size > 1 })
    }

    @Test
    fun `shared paths load and save the same slots everywhere`() {

        chunks().forEach { chunk ->
            val shared = chunk.frame.paths.last()
            assertEquals(1, shared.loads.distinct().size)
            assertTrue(shared.saves.values.distinct().size <= 1)
        }
    }

    @Test
    fun `entries with equal loads share one block only when repeating the loads costs more`() {

        val slots = SlotSet.of(SLOTS) { slot -> slot > 0 }
        val none = SlotSet.of(SLOTS) { false }
        val paths = ChunkPaths(listOf(none, slots, slots, none, slots), emptyMap(), none)

        val shared = paths.entryStubs(EntryStubSizes(load = 8, switchCase = 2, switch = 8))
        val repeated = paths.entryStubs(EntryStubSizes(load = 1, switchCase = 8, switch = 8))

        assertEquals(listOf(listOf(1, 2, 4)), shared.map(EntryStub::entries))
        assertEquals(1..4, shared.single().span)
        assertEquals(4, shared.single().entryAt(3))
        assertEquals(listOf(listOf(1), listOf(2), listOf(4)), repeated.map(EntryStub::entries))
    }

    private fun chunks(split: Int = NARROW_SPLIT): List<PlannedChunk> {
        return ChunkPlanner(methodLimits(), TestChunkNames(), fixture.frames(methodLimits()), split).plan(plan, sizes(0, plan.function.instructions.size)).chunks
    }

    private companion object {
        const val RUN = 1
        const val NARROW_SPLIT = 3
        const val WIDE_SPLIT = 12
        const val SLOTS = 5
    }
}
