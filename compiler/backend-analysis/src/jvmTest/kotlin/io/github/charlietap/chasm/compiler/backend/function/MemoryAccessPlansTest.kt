package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoryAccessPlansTest {

    private val module = module("memory_access_plans")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    @Test
    fun `each access gets the check its address and the earlier accesses allow`() {

        val plan = planner(MemoryMode.Unsafe).plan(code.functions.single())

        assertEquals(
            listOf(BoundsCheck.ConstantAddress, BoundsCheck.Checked, BoundsCheck.Checked, BoundsCheck.Proven),
            accesses(plan).map(plan.accesses::check),
        )
    }

    @Test
    fun `a function read through helpers plans every access as checked`() {

        val plan = planner(MemoryMode.Helper).plan(code.functions.single())

        assertEquals(List(4) { BoundsCheck.Checked }, accesses(plan).map(plan.accesses::check))
    }

    private fun accesses(plan: FunctionPlan): List<Int> {
        return plan.function.instructions.indices.filter { position -> plan.function.instructions[position] is MemoryInstruction }
    }

    private fun planner(memoryMode: MemoryMode): FunctionPlanner {
        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
            memoryMode = memoryMode,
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
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }
}
