package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EdgeTransfersTest {

    private val module = module("edge_transfers")

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val planner = FunctionPlanner(ModuleIndexSpaces(module), usesExceptions = true, MemoryMode.Helper, DataflowSlotKindAnalyzer(), untypedCallPlanner(module, code), CatchPlanner(ModuleIndexSpaces(module)), MemoryAccessPlanner(ModuleIndexSpaces(module)), AggregatePlanner(), EdgeTransfersBuilder(ModuleIndexSpaces(module)), LivenessSolver(MAX_LIVENESS_WORDS), ZeroSizeEstimator(), FunctionWorkspace())

    @Test
    fun `a catch ref handler splits the exception reference out of its payload`() {

        val function = code.functions[REFERENCED]
        val plan = planner.plan(function)
        val handler = plan.edges.handlers.single()
        val caught = checkNotNull(function.exceptions).regions.single().catches.single()

        assertTrue(handler.carriesException)
        assertEquals(caught.payloadSlots.size - 1, handler.payloadSlots.size)
        assertEquals(caught.payloadSlots.last(), handler.referenceSlot)
        assertContentEquals(byteArrayOf(SlotKindFlow.INT, SlotKindFlow.LONG), handler.payloadKinds)
    }

    @Test
    fun `a tail call inside a region leaves the frame and so does not raise into its handler`() {

        val function = code.functions[TAIL_IN_REGION]
        val plan = planner.plan(function)
        val tailCall = function.instructions.indexOfFirst { instruction -> instruction is ControlInstruction.ReturnCall }

        assertTrue(tailCall >= 0)
        assertTrue(plan.regionAt(tailCall) >= 0)
        assertFalse(plan.edges.raises(tailCall))
    }

    @Test
    fun `a call inside nested regions reaches the inner handler before the outer one`() {

        val function = code.functions[NESTED]
        val plan = planner.plan(function)
        val call = callPosition(function)
        val visited = ArrayList<HandlerEdge>()

        plan.edges.forEachHandler(call) { edge -> visited += edge }

        assertTrue(plan.edges.raises(call))
        assertEquals(listOf(true, false), visited.map { edge -> edge.tag != null })
        assertTrue(visited[0].region != visited[1].region)
    }

    @Test
    fun `an instruction outside every region does not raise`() {

        val function = code.functions[RAISE]
        val plan = planner.plan(function)

        function.instructions.indices.forEach { position -> assertFalse(plan.edges.raises(position)) }
    }

    private fun callPosition(function: CirFunction): Int {
        return function.instructions.indexOfFirst { instruction -> instruction is ControlInstruction.Call }
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val RAISE = 0
        const val NESTED = 1
        const val REFERENCED = 2
        const val TAIL_IN_REGION = 4
    }
}
