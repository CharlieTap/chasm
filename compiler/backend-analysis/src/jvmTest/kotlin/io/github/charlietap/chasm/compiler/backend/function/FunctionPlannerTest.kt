package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FunctionPlannerTest {

    private val module = module("function_planner")

    private val code: CirModule = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    @Test
    fun `a function reads memory inline only when it accesses memory`() {

        val planner = planner(usesExceptions = false)

        assertEquals(MemoryMode.Helper, planner.plan(code.functions[ARITHMETIC]).memory)
        assertEquals(MemoryMode.Unsafe, planner.plan(code.functions[LOAD]).memory)
    }

    @Test
    fun `the fresh and restored entries differ exactly on the temporaries a fresh frame leaves uninitialised`() {

        val plan = planner(usesExceptions = false).plan(code.functions[ARITHMETIC])
        val fresh = plan.initialised(FrameEntry.Fresh)
        val restored = plan.initialised(FrameEntry.Restored)

        assertTrue(restored.all { initialised -> initialised })
        fresh.forEachIndexed { slot, initialised -> assertEquals(slot < plan.frame.firstTemporary, initialised, "slot $slot") }
    }

    @Test
    fun `a module that uses exceptions plans one flow for both entries`() {

        val plan = planner(usesExceptions = true).plan(code.functions[ARITHMETIC])

        assertSame(plan.kinds(FrameEntry.Fresh), plan.kinds(FrameEntry.Restored))
    }

    @Test
    fun `each flow is analysed once per function`() {

        val plan = planner(usesExceptions = false).plan(code.functions[ARITHMETIC])

        assertSame(plan.kinds(FrameEntry.Fresh), plan.kinds(FrameEntry.Fresh))
        assertSame(plan.kinds(FrameEntry.Restored), plan.kinds(FrameEntry.Restored))
    }

    @Test
    fun `planning the next function reuses the instruction table storage of the previous plan`() {

        val planner = planner(usesExceptions = false)
        val first = planner.plan(code.functions[ARITHMETIC])
        val firstWrites = first.table.writes.start

        val second = planner.plan(code.functions[LOAD])

        assertSame(firstWrites, second.table.writes.start)
    }

    private fun planner(usesExceptions: Boolean): FunctionPlanner {
        return FunctionPlanner(ModuleIndexSpaces(module), usesExceptions, MemoryMode.Unsafe, DataflowSlotKindAnalyzer(), untypedCallPlanner(module, code), CatchPlanner(ModuleIndexSpaces(module)), MemoryAccessPlanner(ModuleIndexSpaces(module)), AggregatePlanner(), EdgeTransfersBuilder(ModuleIndexSpaces(module)), LivenessSolver(MAX_LIVENESS_WORDS), ZeroSizeEstimator(), FunctionWorkspace())
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val ARITHMETIC = 0
        const val LOAD = 1
    }
}
