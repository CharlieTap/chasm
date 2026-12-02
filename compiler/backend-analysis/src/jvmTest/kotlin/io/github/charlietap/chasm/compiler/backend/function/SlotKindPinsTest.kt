package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.SlotReadTable
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals

class SlotKindPinsTest {

    private val module = module("slot_kind_pins")

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val planner = FunctionPlanner(ModuleIndexSpaces(module), usesExceptions = false, MemoryMode.Helper, DataflowSlotKindAnalyzer(), untypedCallPlanner(module, code), CatchPlanner(ModuleIndexSpaces(module)), MemoryAccessPlanner(ModuleIndexSpaces(module)), AggregatePlanner(), EdgeTransfersBuilder(ModuleIndexSpaces(module)), LivenessSolver(MAX_LIVENESS_WORDS), ZeroSizeEstimator(), FunctionWorkspace())

    @Test
    fun `a conflicting slot overwritten before it is read is not pinned`() {

        val plan = planner.plan(code.functions[OVERWRITTEN_CONFLICT])
        val flow = plan.kinds(FrameEntry.Restored)
        val (_, slot) = conflict(flow, plan.frame.frameSlots, plan.function.instructions.size)

        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(slot))
    }

    @Test
    fun `an instruction whose reads are unknown pins every slot that conflicts where it runs`() {

        val plan = planner.plan(code.functions[OVERWRITTEN_CONFLICT])
        val flow = plan.kinds(FrameEntry.Restored)
        val size = plan.function.instructions.size
        val (position, slot) = conflict(flow, plan.frame.frameSlots, size)
        val unknown = BooleanArray(size).also { flags -> flags[position] = true }

        flow.pinConflicts { SlotReadTable(plan.table.reads.start, plan.table.reads.slots, unknown) }

        assertEquals(SlotKindFlow.INT, flow.pin(slot))
        assertEquals(SlotKindFlow.homeBit(SlotKindFlow.INT), flow.homeMask(slot))
    }

    private fun conflict(
        flow: SlotKindFlow,
        frameSlots: Int,
        size: Int,
    ): Pair<Int, Int> {

        val state = ByteArray(frameSlots)
        for (position in 0 until size) {
            flow.initialKinds(state)
            flow.before(position, state)
            val slot = state.indexOfFirst { kind -> kind == SlotKindFlow.CONFLICT_NARROW }
            if (slot >= 0) {
                return position to slot
            }
        }

        error("no conflicting slot")
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val OVERWRITTEN_CONFLICT = 0
    }
}
