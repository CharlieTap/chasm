package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.basicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlotLivenessTest {

    private val module = module("liveness_shapes")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    @Test
    fun `a function exactly at the word limit is solved and one word over it is not`() {

        val plan = planner().plan(code.functions[RESULT_REUSE])
        val words = (plan.frame.frameSlots + Long.SIZE_BITS - 1) / Long.SIZE_BITS
        val limit = plan.function.instructions.size.toLong() * words

        assertNotNull(LivenessSolver(limit).solve(plan.table, plan.frame, plan.edges))
        assertNull(LivenessSolver(limit - 1).solve(plan.table, plan.frame, plan.edges))
    }

    @Test
    fun `a raising call keeps the old value of the slot its result overwrites live for the handler`() {

        val plan = planner().plan(code.functions[RESULT_REUSE])
        val call = calls(plan).single()

        assertTrue(liveAt(plan, call, FIRST_LOCAL))
    }

    @Test
    fun `a payload the handler receives is not live before the raising call`() {

        val plan = planner().plan(code.functions[PAYLOAD_ONLY])
        val payload = plan.edges.handlers.single().payloadSlots.single()

        assertFalse(liveAt(plan, calls(plan).single(), payload))
    }

    @Test
    fun `an exception reference the handler receives is not live before the raising call`() {

        val plan = planner().plan(code.functions[REFERENCE_ONLY])
        val handler = plan.edges.handlers.single()

        assertTrue(handler.carriesException)
        assertFalse(liveAt(plan, calls(plan).single(), handler.referenceSlot))
    }

    @Test
    fun `a slot the outer handler reads is live at a call inside the inner region`() {

        val plan = planner().plan(code.functions[NESTED_OUTER])

        assertTrue(liveAt(plan, calls(plan).single(), FIRST_LOCAL))
    }

    @Test
    fun `a slot the handler reads is live at both raising calls of one block with a write between them`() {

        val plan = planner().plan(code.functions[TWO_RAISES])
        val (first, second) = calls(plan)

        assertTrue(liveAt(plan, first, FIRST_LOCAL))
        assertTrue(liveAt(plan, second, FIRST_LOCAL))
    }

    @Test
    fun `a call after the region ends does not keep what the region's handler reads live`() {

        val plan = planner().plan(code.functions[AFTER_REGION])
        val (inside, outside) = calls(plan)

        assertTrue(liveAt(plan, inside, SECOND_PARAMETER_FIRST_LOCAL))
        assertFalse(liveAt(plan, outside, SECOND_PARAMETER_FIRST_LOCAL))
    }

    @Test
    fun `a conditional copy does not end the life of its destination`() {

        val plan = planner().plan(code.functions[CONDITIONAL_COPY])
        val position = plan.function.instructions.indexOfFirst { instruction -> instruction is AdminInstruction.JumpIfCopyS || instruction is AdminInstruction.JumpIfCopyI }
        val destination = when (val instruction = plan.function.instructions[position]) {
            is AdminInstruction.JumpIfCopyS -> instruction.destinationSlot
            is AdminInstruction.JumpIfCopyI -> instruction.destinationSlot
            else -> error("no conditional copy")
        }

        assertTrue(liveAt(plan, position, destination))
    }

    @Test
    fun `a range solved on its own agrees with the whole function where nothing leaves the range`() {

        val plan = planner().plan(code.functions[TWO_RAISES])
        val whole = checkNotNull(plan.liveness())
        val size = plan.function.instructions.size
        val within = plan.liveWithin(0, size, UniformExits(LongArray(whole.words)))

        (0 until size).forEach { position ->
            val expected = LongArray(whole.words).also { bits -> whole.addLiveIn(position, bits) }
            val actual = LongArray(whole.words).also { bits -> within.addLiveIn(position, bits) }
            assertContentEquals(expected, actual, "at $position")
        }
    }

    @Test
    fun `a range is solved even when the whole function is over the limit`() {

        val limited = planner(NO_LIVENESS).plan(code.functions[TWO_RAISES])
        val size = limited.function.instructions.size
        val words = (limited.frame.frameSlots + Long.SIZE_BITS - 1) / Long.SIZE_BITS
        val within = limited.liveWithin(0, size, UniformExits(LongArray(words)))
        val expected = (0 until size).map { position -> LongArray(words).also { bits -> within.addLiveIn(position, bits) }.toList() }

        val solved = planner().plan(code.functions[TWO_RAISES])
        val whole = checkNotNull(solved.liveness())

        assertNull(limited.liveness())
        assertEquals((0 until size).map { position -> LongArray(words).also { bits -> whole.addLiveIn(position, bits) }.toList() }, expected)
    }

    @Test
    fun `an instruction whose reads are unknown keeps every slot live`() {

        val graph = graph(raising = booleanArrayOf(false, false, false), handlers = emptyArray())
        val liveness = BlockLiveness(graph, 0, 3, UniformExits(LongArray(graph.words)))

        assertEquals(listOf(listOf(0, 1, 3), listOf(0, 1, 2, 3), emptyList()), (0 until 3).map { position -> liveness.liveAt(position) })
        assertEquals(listOf(3, 4, 0), (0 until 3).map(liveness::liveCount))
    }

    private fun calls(plan: FunctionPlan): List<Int> {
        return plan.function.instructions.indices.filter { position -> plan.function.instructions[position] is ControlInstruction.Call }
    }

    private fun liveAt(
        plan: FunctionPlan,
        position: Int,
        slot: Int,
    ): Boolean {

        val liveness = checkNotNull(plan.liveness())
        val bits = LongArray(liveness.words).also { bits -> liveness.addLiveIn(position, bits) }

        return bits.hasBit(slot)
    }

    private fun planner(livenessLimit: Long = MAX_LIVENESS_WORDS): FunctionPlanner {
        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = true,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = untypedCallPlanner(module, code),
            catchPlanner = CatchPlanner(ModuleIndexSpaces(module)),
            memoryAccessPlanner = MemoryAccessPlanner(ModuleIndexSpaces(module)),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(livenessLimit),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        )
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private fun graph(
        raising: BooleanArray,
        handlers: Array<HandlerEdge>,
    ): LivenessGraph {
        return LivenessGraph(
            slots = 4,
            blocks = basicBlocks(booleanArrayOf(true, false, false), 3),
            successorStart = intArrayOf(0, 1),
            successors = intArrayOf(-1),
            predecessorStart = intArrayOf(0, 0),
            predecessors = IntArray(0),
            handlerStart = intArrayOf(0, handlers.size),
            handlers = handlers,
            handlerBlocks = IntArray(handlers.size),
            raising = raising,
            modes = ByteArray(3),
            writeOffsets = intArrayOf(0, 1, 1, 1),
            writeSlots = intArrayOf(2),
            readOffsets = intArrayOf(0, 0, 0, 0),
            readSlots = IntArray(0),
            unknownReads = booleanArrayOf(false, true, false),
        )
    }

    private fun BlockLiveness.liveAt(position: Int): List<Int> {

        val bits = LongArray(1).also { bits -> addLiveIn(position, bits) }

        return (0 until 4).filter(bits::hasBit)
    }

    private companion object {
        const val RESULT_REUSE = 2
        const val PAYLOAD_ONLY = 3
        const val NESTED_OUTER = 4
        const val TWO_RAISES = 5
        const val AFTER_REGION = 6
        const val CONDITIONAL_COPY = 7
        const val REFERENCE_ONLY = 8
        const val FIRST_LOCAL = 2
        const val SECOND_PARAMETER_FIRST_LOCAL = 3
        const val NO_LIVENESS = 0L
    }
}
