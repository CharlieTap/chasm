package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FunctionShaperTest {

    private val fixture = ShapeFixture("shaper")

    private val instructions = fixture.function.instructions.size

    @Test
    fun `a whole attempt within the limit is kept once and nothing is split`() {

        val method = TestMethod(sizes(METHOD_LIMIT, instructions), "whole")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(method))))

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = true, Shape.Whole)).shape(fixture.function))

        assertEquals(1, method.kept)
        assertEquals(0, method.discarded)
        assertEquals(1, outcome.sites.size)
        assertTrue(emitter.chunkCalls.isEmpty())
    }

    @Test
    fun `a whole method outcome holds no sites when sites are not recorded`() {

        val method = TestMethod(sizes(METHOD_LIMIT, instructions), "whole")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(method))))

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = true, Shape.Whole), recordsSites = false).shape(fixture.function))

        assertEquals(1, method.kept)
        assertTrue(outcome.sites.isEmpty())
    }

    @Test
    fun `a skipped function is split without a whole attempt`() {

        val emitter = TestEmitter()

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = false, Shape.Whole)).shape(fixture.function))

        assertTrue(emitter.wholeCalls.isEmpty())
        assertTrue(outcome.sites.size > 1)
    }

    @Test
    fun `a refused or aborted attempt is split and keeps nothing`() {

        listOf(WholeAttempt.Refused(Refusal.Homes), WholeAttempt.Aborted(sizes(GUARD_REACHED, instructions), position = 1)).forEach { attempt ->
            val emitter = TestEmitter(ArrayDeque(listOf(attempt)))

            val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = true, Shape.Whole)).shape(fixture.function))

            assertEquals(1, emitter.wholeCalls.size)
            assertTrue(outcome.sites.size > 1)
        }
    }

    @Test
    fun `a rejected attempt is the outcome and never falls through to a split`() {

        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Rejected("no"))))

        val outcome = assertIs<FunctionOutcome.Rejected>(shaper(emitter, TestPolicy(attempts = true, Shape.Whole)).shape(fixture.function))

        assertEquals("no", outcome.reason)
        assertTrue(emitter.chunkCalls.isEmpty())
    }

    @Test
    fun `an attempt the policy splits is discarded exactly once before the split`() {

        val method = TestMethod(sizes(OVER_LIMIT, instructions), "inline")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(method))))

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = true, Shape.Split)).shape(fixture.function))

        assertEquals(0, method.kept)
        assertEquals(1, method.discarded)
        assertTrue(outcome.sites.size > 1)
    }

    @Test
    fun `a helper attempt within the limit replaces the discarded inline attempt`() {

        val inline = TestMethod(sizes(OVER_LIMIT, instructions), "inline")
        val helper = TestMethod(sizes(METHOD_LIMIT, instructions), "helper")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(inline), WholeAttempt.Emitted(helper))))

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = true, Shape.WholeWithHelperMemory)).shape(fixture.function))

        assertEquals(1, inline.discarded)
        assertEquals(1, helper.kept)
        assertEquals(listOf(fixture.plan().memory, MemoryMode.Helper), emitter.wholeCalls)
        assertEquals(1, outcome.sites.size)
    }

    @Test
    fun `a helper attempt over the limit is discarded and the split is cut on the first attempt's sizes`() {

        val inline = TestMethod(sizes(OVER_LIMIT, instructions), "inline")
        val helper = TestMethod(sizes(OVER_LIMIT + 1, instructions), "helper")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(inline), WholeAttempt.Emitted(helper))))
        val cutSizes = RecordingCutSizes()

        val outcome = shaper(emitter, TestPolicy(attempts = true, Shape.WholeWithHelperMemory), cutSizes = cutSizes).shape(fixture.function)

        assertIs<FunctionOutcome.Emitted>(outcome)
        assertEquals(1, inline.discarded)
        assertEquals(1, helper.discarded)
        assertEquals(0, helper.kept)
        assertEquals(listOf(OVER_LIMIT), cutSizes.measured)
    }

    @Test
    fun `a rejected helper attempt rejects the function without a split`() {

        val inline = TestMethod(sizes(OVER_LIMIT, instructions), "inline")
        val emitter = TestEmitter(ArrayDeque(listOf(WholeAttempt.Emitted(inline), WholeAttempt.Rejected("helper"))))

        val outcome = assertIs<FunctionOutcome.Rejected>(shaper(emitter, TestPolicy(attempts = true, Shape.WholeWithHelperMemory)).shape(fixture.function))

        assertEquals("helper", outcome.reason)
        assertEquals(1, inline.discarded)
        assertTrue(emitter.chunkCalls.isEmpty())
    }

    @Test
    fun `an inline group whose first chunk overflows still emits its later chunks and the dispatcher charges a cost from round zero`() {

        val emitter = TestEmitter(
            overflows = { round, chunk -> round == 0 && chunk.ordinal == 0 },
            frameCosts = { chunk -> if (chunk.ordinal == EXPENSIVE_CHUNK) EXPENSIVE_COST else 1 },
        )

        val outcome = assertIs<FunctionOutcome.Emitted>(shaper(emitter, TestPolicy(attempts = false, Shape.Whole)).shape(fixture.function))

        val firstRound = emitter.chunkCalls.first()
        val chunkCount = firstRound.size
        assertEquals((0 until chunkCount).toList(), firstRound)
        assertEquals(listOf(0, chunkCount), emitter.chunkCalls[1])
        val dispatched = checkNotNull(emitter.dispatched)
        assertEquals((0..chunkCount).toList(), dispatched.map { chunk -> chunk.ordinal })
        assertEquals(EXPENSIVE_COST, dispatched.maxOf { chunk -> chunk.frameCost })
        val plan = checkNotNull(emitter.finalPlan)
        assertTrue(plan.chunks[chunkCount].start < plan.chunks[1].start)
        assertEquals(chunkCount + 1, outcome.sites.size)
        assertEquals(chunkCount + 2, outcome.methods.size)
    }

    @Test
    fun `helpers answering detached groups in reverse order give the serial ids and ordinals`() {

        val overflows: (Int, PlannedChunk) -> Boolean = { round, chunk -> round == 0 && (chunk.ordinal == 0 || chunk.ordinal == SECOND_OVERFLOW) }
        val serial = TestEmitter(overflows = overflows)
        val helped = TestEmitter(overflows = overflows)
        val limits = methodLimits(chunkGroupInstructions = GROUP_INSTRUCTIONS)

        shaper(serial, TestPolicy(attempts = false, Shape.Whole), limits = limits).shape(fixture.function)
        shaper(helped, TestPolicy(attempts = false, Shape.Whole), limits = limits, helpers = ReversingHelpers(TestEmitter(overflows = overflows))).shape(fixture.function)

        val serialPlan = checkNotNull(serial.finalPlan)
        val helpedPlan = checkNotNull(helped.finalPlan)
        assertTrue(serialPlan.groups.size > 1)
        assertEquals(serialPlan.chunks.map { chunk -> chunk.start to chunk.ordinal }, helpedPlan.chunks.map { chunk -> chunk.start to chunk.ordinal })
        assertContentEquals(
            IntArray(instructions) { position -> serialPlan.continuations.id(position) },
            IntArray(instructions) { position -> helpedPlan.continuations.id(position) },
        )
        assertEveryEnteredTargetResolves(fixture.plan(), helpedPlan)
    }

    private fun assertEveryEnteredTargetResolves(
        plan: FunctionPlan,
        chunks: ChunkPlan,
    ) {

        val jumps = plan.table.jumps
        for (source in 0 until instructions) {
            for (edge in jumps.start[source] until jumps.end(source)) {
                val target = jumps.targets[edge]
                if (target >= instructions) {
                    continue
                }
                val holder = chunks.chunks.single { chunk -> target in chunk.start until chunk.end }
                if (source !in holder.start until holder.end) {
                    assertTrue(target in holder.entries, "$source -> $target")
                    assertTrue(chunks.continuations.id(target) >= 0, "$source -> $target")
                }
            }
        }
    }

    private fun shaper(
        emitter: FunctionEmitter<Nothing>,
        policy: ShapePolicy,
        limits: MethodLimits = methodLimits(),
        cutSizes: CutSizes = MeasuredCutSizes(),
        helpers: ChunkHelpers<Nothing> = NoChunkHelpers(),
        recordsSites: Boolean = true,
    ): FunctionShaper<Nothing> {

        val chunkPlanner = ChunkPlanner(limits, TestChunkNames(), fixture.frames(limits), FORCED_INSTRUCTIONS)
        val ledger = SilentShapeLedger()

        return FunctionShaper(
            planner = fixture.planner(),
            limits = limits,
            cutSizes = cutSizes,
            policy = policy,
            chunkPlanner = chunkPlanner,
            emitter = emitter,
            completion = OwnerChunkCompletion(chunkPlanner, helpers, ledger),
            ledger = ledger,
            recordsSites = recordsSites,
        )
    }

    private class RecordingCutSizes : CutSizes {

        val measured = ArrayList<Int>()

        override fun sizes(
            plan: FunctionPlan,
            measured: MethodSizes,
            measuredPositions: Int,
        ): MethodSizes {
            this.measured += measured.total
            return measured
        }
    }

    private class ReversingHelpers(
        private val emitter: FunctionEmitter<Nothing>,
    ) : ChunkHelpers<Nothing> {

        override val buildsOnOtherWorkers: Boolean = true

        override fun offer(
            plan: FunctionPlan,
            chunks: ChunkPlan,
            groups: List<ChunkGroup>,
        ): OfferedGroups<Nothing> {
            return Answered(groups.map { group -> GroupResult(group, emitter.chunks(plan, chunks, group)) }.reversed())
        }

        private class Answered(
            private val answers: List<GroupResult<Nothing>>,
        ) : OfferedGroups<Nothing> {

            override fun claim(): ChunkGroup? {
                return null
            }

            override fun results(): List<GroupResult<Nothing>> {
                return answers
            }

            override fun close() {}
        }
    }

    private companion object {
        const val OVER_LIMIT = METHOD_LIMIT + 50
        const val GUARD_REACHED = 200
        const val FORCED_INSTRUCTIONS = 4
        const val GROUP_INSTRUCTIONS = 8
        const val EXPENSIVE_CHUNK = 2
        const val EXPENSIVE_COST = 77
        const val SECOND_OVERFLOW = 3
    }
}
