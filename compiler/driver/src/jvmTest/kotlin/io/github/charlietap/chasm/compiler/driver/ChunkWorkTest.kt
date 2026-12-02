package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.function.AggregatePlanner
import io.github.charlietap.chasm.compiler.backend.function.CallPlanner
import io.github.charlietap.chasm.compiler.backend.function.CatchPlanner
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.EdgeTransfersBuilder
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.LivenessSolver
import io.github.charlietap.chasm.compiler.backend.function.MAX_LIVENESS_WORDS
import io.github.charlietap.chasm.compiler.backend.function.MemoryAccessPlanner
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SignatureIds
import io.github.charlietap.chasm.compiler.backend.function.ZeroSizeEstimator
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkNames
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.OfferedGroups
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.validator.WasmModuleValidator
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ChunkWorkTest {

    private val plan = functionPlan()

    private val chunks = chunkPlan(plan)

    @Test
    fun `one worker builds every group of its own round`() {

        val work = ChunkWork<Nothing>(units = 1)
        val unit = work.claimUnit()
        val offered = work.offer(plan, chunks, groups(GROUPS))

        val claimed = generateSequence { offered.claim() }.map { group -> group.id }.toList()
        val results = offered.results()
        work.finishUnit()
        work.helpUntilClosed(ACTIVE, RecordingBuilder())

        assertEquals(0, unit)
        assertEquals((0 until GROUPS).toList(), claimed)
        assertTrue(results.isEmpty())
    }

    @Test
    fun `a helper builds a group its owner has not claimed and the owner waits for it`() {

        val work = ChunkWork<Nothing>(units = 1)
        work.claimUnit()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val helper = RecordingBuilder(started = started, release = release)
        val offered = work.offer(plan, chunks, groups(2))
        val helping = thread { work.helpUntilClosed(ACTIVE, helper) }

        assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS))
        val owned = generateSequence { offered.claim() }.map { group -> group.id }.toList()
        release.countDown()
        val helped = offered.results().map { result -> result.group.id }
        work.finishUnit()
        helping.join()

        assertEquals(listOf(1), owned)
        assertEquals(listOf(0), helped)
        assertEquals(listOf(0), helper.built)
    }

    @Test
    fun `a waiting helper stays while the last unit has not published its split`() {

        val work = ChunkWork<Nothing>(units = 1)
        work.claimUnit()
        val helper = RecordingBuilder()
        val waiting = CountDownLatch(1)
        val helping = thread {
            waiting.countDown()
            work.helpUntilClosed(ACTIVE, helper)
        }

        assertTrue(waiting.await(WAIT_SECONDS, TimeUnit.SECONDS))
        Thread.sleep(LATE_MILLIS)
        val offered = work.offer(plan, chunks, groups(1))
        val helped = awaitResults(offered)
        work.finishUnit()
        helping.join(WAIT_SECONDS * MILLIS)

        assertTrue(!helping.isAlive)
        assertEquals(listOf(0), helped)
        assertEquals(listOf(0), helper.built)
    }

    @Test
    fun `a failing helper is reported by its owner only after every claimed group returned`() {

        val work = ChunkWork<Nothing>(units = 1)
        work.claimUnit()
        val pausedStarted = CountDownLatch(1)
        val releasePaused = CountDownLatch(1)
        val returned = Collections.synchronizedList(ArrayList<Int>())
        val failing = RecordingBuilder(failure = IllegalStateException("helper failed"), returned = returned)
        val paused = RecordingBuilder(started = pausedStarted, release = releasePaused, returned = returned)
        val offered = work.offer(plan, chunks, groups(2))
        val pausedThread = thread { work.help(ACTIVE, paused) }
        assertTrue(pausedStarted.await(WAIT_SECONDS, TimeUnit.SECONDS))
        val failingThread = thread { work.help(ACTIVE, failing) }
        failingThread.join()

        val releaser = thread {
            Thread.sleep(LATE_MILLIS)
            returned += RELEASED
            releasePaused.countDown()
        }
        val failure = assertFailsWith<IllegalStateException> { offered.results() }
        work.finishUnit()
        pausedThread.join()
        releaser.join()

        assertEquals("helper failed", failure.message)
        assertEquals(listOf(1, RELEASED, 0), returned)
    }

    @Test
    fun `a cancelled helper completes its group with the cancellation so its owner stops waiting`() {

        val work = ChunkWork<Nothing>(units = 1)
        work.claimUnit()
        val offered = work.offer(plan, chunks, groups(1))
        val cancelled = ParallelTaskScope { throw CancellationException("cancelled") }

        val helper = thread { runCatching { work.help(cancelled, RecordingBuilder()) } }
        helper.join()

        assertFailsWith<CancellationException> { offered.results() }
        work.finishUnit()
    }

    @Test
    fun `closing a round withdraws its unclaimed groups and waits for claimed ones`() {

        val work = ChunkWork<Nothing>(units = 1)
        work.claimUnit()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = Collections.synchronizedList(ArrayList<Int>())
        val helper = RecordingBuilder(started = started, release = release, returned = returned)
        val offered = work.offer(plan, chunks, groups(GROUPS))
        val helping = thread { work.help(ACTIVE, helper) }
        assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS))

        val releaser = thread {
            Thread.sleep(LATE_MILLIS)
            returned += RELEASED
            release.countDown()
        }
        offered.close()
        returned += CLOSED
        work.finishUnit()
        work.helpUntilClosed(ACTIVE, helper)
        helping.join()
        releaser.join()

        assertEquals(listOf(RELEASED, 0, CLOSED), returned)
        assertEquals(null, offered.claim())
        assertEquals(listOf(0), helper.built)
    }

    @Test
    fun `two modules offering at once each receive only their own groups`() {

        val first = ChunkWork<Nothing>(units = 1)
        val second = ChunkWork<Nothing>(units = 1)
        first.claimUnit()
        second.claimUnit()
        val firstHelper = RecordingBuilder()
        val secondHelper = RecordingBuilder()
        val firstOffered = first.offer(plan, chunks, groups(GROUPS))
        val secondOffered = second.offer(plan, chunks, groups(GROUPS, base = SECOND_BASE))

        val helpers = listOf(
            thread { first.helpUntilClosed(ACTIVE, firstHelper) },
            thread { second.helpUntilClosed(ACTIVE, secondHelper) },
        )
        val firstIds = awaitResults(firstOffered) + generateSequence { firstOffered.claim() }.map { group -> group.id }.toList()
        val secondIds = awaitResults(secondOffered) + generateSequence { secondOffered.claim() }.map { group -> group.id }.toList()
        first.finishUnit()
        second.finishUnit()
        helpers.forEach(Thread::join)

        assertTrue(firstHelper.built.all { id -> id < SECOND_BASE })
        assertTrue(secondHelper.built.all { id -> id >= SECOND_BASE })
        assertEquals((0 until GROUPS).toList(), firstIds.sorted())
        assertEquals((SECOND_BASE until SECOND_BASE + GROUPS).toList(), secondIds.sorted())
    }

    private fun awaitResults(offered: OfferedGroups<Nothing>): List<Int> {

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        while (System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
            val claimable = offered.claim()
            if (claimable == null) {
                return offered.results().map { result -> result.group.id }
            }
            error("the helper did not claim group ${claimable.id}")
        }
        error("no results")
    }

    private fun groups(
        count: Int,
        base: Int = 0,
    ): List<ChunkGroup> {
        return List(count) { index -> ChunkGroup(base + index, "Owner${base + index}", detached = true, chunks = emptyList()) }
    }

    private fun thread(body: () -> Unit): Thread {
        return Thread(body).apply(Thread::start)
    }

    private class RecordingBuilder(
        private val started: CountDownLatch = CountDownLatch(0),
        private val release: CountDownLatch = CountDownLatch(0),
        private val failure: Throwable? = null,
        private val returned: MutableList<Int> = Collections.synchronizedList(ArrayList()),
    ) : ChunkGroupBuilder<Nothing> {

        val built: MutableList<Int> = Collections.synchronizedList(ArrayList())

        override fun build(
            plan: FunctionPlan,
            chunks: ChunkPlan,
            group: ChunkGroup,
        ): ChunkResult<Nothing> {
            built += group.id
            started.countDown()
            release.await()
            returned += group.id
            if (failure != null) {
                throw failure
            }
            return ChunkResult.Emitted(group, emptyList(), emptyList(), code = null, facts = null)
        }
    }

    private class TestChunkNames : ChunkNames {

        override fun owner(function: CirFunction): String {
            return "Owner"
        }

        override fun group(
            function: CirFunction,
            group: Int,
        ): String {
            return "Group$group"
        }

        override fun chunk(
            owner: String,
            function: CirFunction,
            ordinal: Int,
        ): MethodRef {
            return MethodRef(owner, "chunk$ordinal", emptyList(), "V")
        }
    }

    private fun module(): Module {
        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, SINGLE_FUNCTION).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        return WasmModuleValidator(config, decoded).getOrThrow { failure -> IllegalStateException(failure.toString()) }
    }

    private fun functionPlan(): FunctionPlan {

        val module = module()
        val spaces = ModuleIndexSpaces(module)
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val summarizer = FunctionSummarizer(spaces, ReferenceTests(module.definedTypes))

        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = CallPlanner(spaces, CallEffects(code, spaces, code.functions.map(summarizer::summarize)), SignatureIds(IntArray(spaces.typeCount)), false),
            catchPlanner = CatchPlanner(spaces),
            memoryAccessPlanner = MemoryAccessPlanner(spaces),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        ).plan(code.functions.single())
    }

    private fun chunkPlan(plan: FunctionPlan): ChunkPlan {

        val module = module()
        val frames = ChunkFramePlanner(LIMITS, FunctionSummarizer(ModuleIndexSpaces(module), ReferenceTests(module.definedTypes)))

        return ChunkPlanner(LIMITS, TestChunkNames(), frames, forcedInstructions = 1).plan(plan, plan.estimate.sizes())
    }

    private companion object {
        const val GROUPS = 3
        const val SECOND_BASE = 100
        const val RELEASED = -1
        const val CLOSED = -2
        const val WAIT_SECONDS = 10L
        const val MILLIS = 1_000L
        const val LATE_MILLIS = 200L
        const val POLL_MILLIS = 50L
        val ACTIVE = ParallelTaskScope {}
        val LIMITS = MethodLimits(
            method = 8_000,
            chunk = 8_000,
            chunkOverhead = 0,
            exactBand = 0,
            chunkInstructions = 2_000,
            chunkGroupInstructions = 8_000,
            chunkTableExits = 64,
            dispatcher = 8_000,
            homes = 65_535,
            frame = 65_535,
            guard = Int.MAX_VALUE,
        )
        val SINGLE_FUNCTION = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6d,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x06,
            0x01,
            0x60,
            0x01,
            0x7f,
            0x01,
            0x7f,
            0x03,
            0x02,
            0x01,
            0x00,
            0x0a,
            0x0c,
            0x01,
            0x0a,
            0x00,
            0x20,
            0x00,
            0x41,
            0x01,
            0x6a,
            0x41,
            0x02,
            0x6a,
            0x0b,
        )
    }
}
