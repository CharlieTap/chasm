package io.github.charlietap.chasm.compiler.backend.shape

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChunkPlannerTest {

    private val fixture = ShapeFixture("shaper")

    private val plan = fixture.plan()

    private val instructions = fixture.function.instructions.size

    @Test
    fun `cuts follow the size budget and every chunk start has an id`() {

        val before = IntArray(instructions + 1) { position -> position * UNITS_PER_INSTRUCTION }
        val chunks = ChunkPlanner(methodLimits(), TestChunkNames(), fixture.frames(methodLimits()), forcedInstructions = null)
            .plan(plan, io.github.charlietap.chasm.compiler.backend.function.MethodSizes(before.last(), before, 0))

        assertTrue(chunks.chunks.size > 1)
        chunks.chunks.forEach { chunk ->
            assertTrue((chunk.end - chunk.start) * UNITS_PER_INSTRUCTION <= CHUNK_BUDGET, "${chunk.start}-${chunk.end}")
            assertTrue(chunks.continuations.id(chunk.start) >= 0)
            assertEquals(chunk.start, chunk.entries.first())
        }
        assertEquals((chunks.chunks.indices).toList(), chunks.chunks.map { chunk -> chunk.ordinal })
    }

    @Test
    fun `a measured recut whose formula lands on the start or the end is clamped strictly inside`() {

        val planner = ChunkPlanner(methodLimits(), TestChunkNames(), fixture.frames(methodLimits()), forcedInstructions = WIDE_CHUNKS)
        val chunks = planner.plan(plan, sizes(0, instructions))
        val chunk = chunks.chunks.first { candidate -> candidate.end - candidate.start > 2 }

        val huge = planner.recut(plan, chunks, listOf(CutRequest(chunk, measured = Int.MAX_VALUE)))
        val tiny = planner.recut(plan, chunks, listOf(CutRequest(chunk, measured = 1)))

        assertEquals(chunk.start + 1, huge.chunks.single { part -> part.ordinal == chunk.ordinal }.end)
        assertEquals(chunk.end - 1, tiny.chunks.single { part -> part.ordinal == chunk.ordinal }.end)
    }

    @Test
    fun `a recut keeps the first part's ordinal and name and gives the second part the next ordinal without moving any id`() {

        val planner = ChunkPlanner(methodLimits(), TestChunkNames(), fixture.frames(methodLimits()), forcedInstructions = WIDE_CHUNKS)
        val chunks = planner.plan(plan, sizes(0, instructions))
        val chunk = chunks.chunks.first { candidate -> candidate.end - candidate.start > 2 }

        val recut = planner.recut(plan, chunks, listOf(CutRequest(chunk, measured = 0)))

        val first = recut.chunks.single { part -> part.ordinal == chunk.ordinal }
        val second = recut.chunks.single { part -> part.ordinal == chunks.chunks.size }
        assertEquals(chunk.start, first.start)
        assertEquals(chunk.method, first.method)
        assertEquals(first.end, second.start)
        assertEquals(chunk.end, second.end)
        assertEquals(listOf(first, second), recut.pending.single().chunks)
        assertEquals(1, recut.round)
        for (position in 0 until instructions) {
            val before = chunks.continuations.id(position)
            if (before >= 0) {
                assertEquals(before, recut.continuations.id(position), "position $position")
            }
        }
        assertTrue(recut.continuations.id(second.start) >= 0)
    }

    private companion object {
        const val UNITS_PER_INSTRUCTION = 10
        const val CHUNK_BUDGET = 50
        const val WIDE_CHUNKS = 12
    }
}
