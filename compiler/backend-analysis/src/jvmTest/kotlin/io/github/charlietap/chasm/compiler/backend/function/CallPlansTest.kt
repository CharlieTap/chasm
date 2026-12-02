package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CallPlansTest {

    private val module = module("call_kinds")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val analysis = CallEffects(code, spaces, code.functions.map(FunctionSummarizer(spaces, ReferenceTests(module.definedTypes))::summarize))

    private val planner = FunctionPlanner(
        spaces = spaces,
        usesExceptions = false,
        memoryMode = MemoryMode.Helper,
        slotKinds = DataflowSlotKindAnalyzer(),
        callPlanner = CallPlanner(spaces, analysis, SignatureIds(intArrayOf(UNARY_SIGNATURE, SignatureId.NONE, SignatureId.NONE)), elidesDeadRefresh = false),
        catchPlanner = CatchPlanner(spaces),
        memoryAccessPlanner = MemoryAccessPlanner(spaces),
        aggregatePlanner = AggregatePlanner(),
        edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
        livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
        sizeEstimator = ZeroSizeEstimator(),
        workspace = FunctionWorkspace(),
    )

    @Test
    fun `each call site gets the kind its target and signature decide`() {

        val function = code.functions[CALLS]
        val calls = planner.plan(function).calls

        assertEquals(
            listOf(CallKind.Direct, CallKind.Bridge, CallKind.TypedIndirect, CallKind.Bridge, CallKind.TypedReference, CallKind.PendingTail),
            kinds(function, calls),
        )
    }

    @Test
    fun `a typed site carries its signature and refreshes memory, a bridge also polls unwinding`() {

        val function = code.functions[CALLS]
        val calls = planner.plan(function).calls
        val positions = sites(function, calls)

        assertEquals(UNARY_SIGNATURE, calls.signature(positions[2]).index)
        assertFalse(calls.signature(positions[3]).exists)
        assertTrue(calls.aftermath(positions[2]).refreshesMemory)
        assertFalse(calls.aftermath(positions[2]).pollsUnwinding)
        assertTrue(calls.aftermath(positions[1]).pollsUnwinding)
        assertTrue(calls.bridges(positions[2]))
        assertFalse(calls.bridges(positions[0]))
        assertFalse(calls.bridges(positions[5]))
    }

    @Test
    fun `a direct call to a function that cannot grow memory needs no refresh`() {

        val function = code.functions[CALLS]
        val calls = planner.plan(function).calls

        assertFalse(calls.aftermath(sites(function, calls)[0]).refreshesMemory)
        assertEquals(LOCAL_FUNCTION, calls.callee(sites(function, calls)[0]).index)
    }

    @Test
    fun `with dead refresh elision a refresh nothing reads before the function returns is dropped and one read by a load is kept`() {

        val eliding = FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = CallPlanner(spaces, analysis, SignatureIds(IntArray(spaces.typeCount) { SignatureId.NONE }), elidesDeadRefresh = true),
            catchPlanner = CatchPlanner(spaces),
            memoryAccessPlanner = MemoryAccessPlanner(spaces),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        )
        val loaded = eliding.plan(code.functions[REFRESH_THEN_LOAD]).calls
        val loadedSite = sites(code.functions[REFRESH_THEN_LOAD], loaded).single()
        assertTrue(loaded.aftermath(loadedSite).refreshesMemory)

        val returned = eliding.plan(code.functions[REFRESH_THEN_RETURN]).calls
        val returnedSite = sites(code.functions[REFRESH_THEN_RETURN], returned).single()
        assertFalse(returned.aftermath(returnedSite).refreshesMemory)
        assertTrue(returned.aftermath(returnedSite).pollsUnwinding)
    }

    @Test
    fun `a self tail call outside every region restarts the function`() {

        val function = code.functions[RESTART]

        assertEquals(listOf(CallKind.SelfRestart), kinds(function, planner.plan(function).calls))
    }

    private fun sites(
        function: CirFunction,
        calls: CallPlans,
    ): List<Int> {
        return function.instructions.indices.filter { position -> calls.kind(position) != CallKind.None }
    }

    private fun kinds(
        function: CirFunction,
        calls: CallPlans,
    ): List<CallKind> {
        return sites(function, calls).map(calls::kind)
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val CALLS = 1
        const val RESTART = 2
        const val REFRESH_THEN_LOAD = 3
        const val REFRESH_THEN_RETURN = 4
        const val LOCAL_FUNCTION = 1
        const val UNARY_SIGNATURE = 0
    }
}
