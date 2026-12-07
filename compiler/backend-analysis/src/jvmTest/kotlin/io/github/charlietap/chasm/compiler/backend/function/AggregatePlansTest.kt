package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AggregatePlansTest {

    private val module = module("aggregate_proofs")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val planner = planner(AggregatePlanner())

    private fun planner(aggregatePlanner: AggregatePlanner): FunctionPlanner {
        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = untypedCallPlanner(module, code),
            catchPlanner = CatchPlanner(spaces),
            memoryAccessPlanner = MemoryAccessPlanner(spaces),
            aggregatePlanner = aggregatePlanner,
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        )
    }

    @Test
    fun `a struct read straight after its allocation needs no null test`() {
        assertEquals(listOf(true), nonNull(AFTER_NEW))
    }

    @Test
    fun `a second read of a receiver the first read dereferenced needs no null test`() {
        assertEquals(listOf(false, true), nonNull(TWICE))
    }

    @Test
    fun `a read of what a call returned keeps its null test`() {
        assertEquals(listOf(false), nonNull(AFTER_CALL))
    }

    @Test
    fun `a write of the receiver slot ends what was known about it`() {
        assertEquals(listOf(false, false), nonNull(KILLED))
    }

    @Test
    fun `a fact known on only one path into a join does not hold after it`() {
        assertEquals(listOf(false, false), nonNull(JOIN))
    }

    @Test
    fun `the non null edge of a null branch proves its operand`() {
        assertEquals(listOf(true), nonNull(NON_NULL_EDGE))
    }

    @Test
    fun `an immediate index below the immediate length of an array allocated in the block needs no bounds test`() {

        val function = code.functions[BOUNDS]
        val plans = planner.plan(function).aggregates
        val reads = function.instructions.indices.filter { position -> function.instructions[position] is AggregateInstruction.ArrayGetI }

        assertEquals(listOf(true, false), reads.map(plans::indexProvenInBounds))
    }

    @Test
    fun `an array allocated before a try region needs no bounds test for an immediate index inside it`() {

        val module = module("aggregate_try")
        val spaces = ModuleIndexSpaces(module)
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val planner = FunctionPlanner(
            spaces = spaces,
            usesExceptions = true,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = untypedCallPlanner(module, code),
            catchPlanner = CatchPlanner(spaces),
            memoryAccessPlanner = MemoryAccessPlanner(spaces),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        )

        val function = code.functions.single()
        val plans = planner.plan(function).aggregates
        val read = function.instructions.indices.single { position -> function.instructions[position] is AggregateInstruction.ArrayGetI }

        assertTrue(plans.indexProvenInBounds(read))
    }

    @Test
    fun `a second struct read of a receiver the first read cast keeps the established type`() {
        assertEquals(listOf(false, true), established(TWICE, planner))
    }

    @Test
    fun `receivers past the type proof storage keep their casts`() {
        assertEquals(listOf(false, false), established(TWICE, planner(AggregatePlanner(typeCells = 0))))
    }

    @Test
    fun `a function without struct receivers proves no types`() {

        val function = code.functions[BOUNDS]
        val plans = planner.plan(function).aggregates

        assertEquals(List(function.instructions.size) { false }, function.instructions.indices.map(plans::receiverTypeEstablished))
    }

    @Test
    fun `planning aggregates proves no types until a lowering asks for one`() {

        val plans = planner.plan(code.functions[TWICE]).aggregates

        assertFalse(plans.receiverTypesProven)
        plans.receiverTypeEstablished(0)
        assertTrue(plans.receiverTypesProven)
    }

    private fun established(
        function: Int,
        planner: FunctionPlanner,
    ): List<Boolean> {

        val cir = code.functions[function]
        val plans = planner.plan(cir).aggregates

        return cir.instructions.indices.filter { position -> cir.instructions[position] is AggregateInstruction.StructGetS }
            .map(plans::receiverTypeEstablished)
    }

    private fun nonNull(function: Int): List<Boolean> {

        val cir = code.functions[function]
        val plans = planner.plan(cir).aggregates

        return cir.instructions.indices.filter { position -> cir.instructions[position] is AggregateInstruction.StructGetS }
            .map(plans::receiverProvenNonNull)
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val AFTER_NEW = 1
        const val TWICE = 2
        const val AFTER_CALL = 3
        const val KILLED = 4
        const val JOIN = 5
        const val NON_NULL_EDGE = 6
        const val BOUNDS = 7
    }
}
