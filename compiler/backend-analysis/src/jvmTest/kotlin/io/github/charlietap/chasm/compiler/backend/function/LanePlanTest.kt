package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals

class LanePlanTest {

    private val module = module("lanes_and_uses")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val planner = FunctionPlanner(spaces, usesExceptions = false, MemoryMode.Helper, DataflowSlotKindAnalyzer(), untypedCallPlanner(module, code), CatchPlanner(ModuleIndexSpaces(module)), MemoryAccessPlanner(ModuleIndexSpaces(module)), AggregatePlanner(), EdgeTransfersBuilder(spaces), LivenessSolver(MAX_LIVENESS_WORDS), ZeroSizeEstimator(), FunctionWorkspace())

    @Test
    fun `the largest bridged call site sets the value lane`() {

        val plan = planner.plan(code.functions[MIXED])
        val lanes = LanePlanner().plan(plan)

        assertEquals(4, lanes.valueWords)
    }

    @Test
    fun `a function without bridged calls needs no value lane`() {

        val plan = planner.plan(code.functions[COUNTER])
        val lanes = LanePlanner().plan(plan)

        assertEquals(0, lanes.valueWords)
    }

    @Test
    fun `a bridged call that takes and returns nothing still needs one value word`() {

        val plan = planner.plan(code.functions[NOTHING_BRIDGED])
        val lanes = LanePlanner().plan(plan)

        assertEquals(1, lanes.valueWords)
    }

    @Test
    fun `tail calls and throws need no value lane`() {

        val plan = planner.plan(code.functions[TAIL_AND_THROW])
        val lanes = LanePlanner().plan(plan)

        assertEquals(0, lanes.valueWords)
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val MIXED = 1
        const val COUNTER = 2
        const val NOTHING_BRIDGED = 4
        const val TAIL_AND_THROW = 5
    }
}
