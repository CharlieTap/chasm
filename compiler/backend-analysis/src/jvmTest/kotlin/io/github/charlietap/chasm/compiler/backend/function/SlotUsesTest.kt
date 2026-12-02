package io.github.charlietap.chasm.compiler.backend.function

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlotUsesTest {

    private val module = module("lanes_and_uses")

    private val spaces = ModuleIndexSpaces(module)

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    @Test
    fun `a loop counter outweighs a slot used once`() {

        val uses = planner(MAX_LIVENESS_WORDS).plan(code.functions[COUNTER]).uses()

        assertTrue(uses.weight(LOOP_COUNTER_SLOT) > uses.weight(WRITTEN_FIRST_SLOT))
    }

    @Test
    fun `a parameter that is read is not read before it is written`() {

        val uses = planner(MAX_LIVENESS_WORDS).plan(code.functions[COUNTER]).uses()

        assertFalse(uses.readBeforeWritten(PARAMETER_SLOT))
    }

    @Test
    fun `a local written before it is read is not read before it is written`() {

        val uses = planner(MAX_LIVENESS_WORDS).plan(code.functions[COUNTER]).uses()

        assertFalse(uses.readBeforeWritten(WRITTEN_FIRST_SLOT))
    }

    @Test
    fun `an unset local that is read is read before it is written`() {

        val uses = planner(MAX_LIVENESS_WORDS).plan(code.functions[UNINITIALISED]).uses()

        assertTrue(uses.readBeforeWritten(UNSET_LOCAL_SLOT))
    }

    @Test
    fun `without liveness every local counts as read before it is written and no parameter does`() {

        val plan = planner(NO_LIVENESS).plan(code.functions[COUNTER])
        val uses = plan.uses()

        assertNull(plan.liveness())
        assertFalse(uses.readBeforeWritten(PARAMETER_SLOT))
        assertTrue(uses.readBeforeWritten(WRITTEN_FIRST_SLOT))
        assertTrue(uses.readBeforeWritten(LOOP_COUNTER_SLOT))
    }

    @Test
    fun `the weight of a slot read in deep loops more times than an int holds stops at the largest int`() {

        val uses = planner(NO_LIVENESS).plan(deeplyRepeatedRead()).uses()

        assertEquals(Int.MAX_VALUE, uses.weight(PARAMETER_SLOT))
    }

    private fun deeplyRepeatedRead(): CirFunction {

        val base = code.functions[COUNTER]
        val read = AdminInstruction.CopySlot(sourceSlot = PARAMETER_SLOT, destinationSlot = WRITTEN_FIRST_SLOT)
        val backwards = AdminInstruction.JumpIfS(operandSlot = PARAMETER_SLOT, target = InstructionIndex(0))
        val instructions = ArrayList<Instruction>(REPEATED_READS + LOOP_DEPTH + 1)
        repeat(REPEATED_READS) { instructions += read }
        repeat(LOOP_DEPTH) { instructions += backwards }
        instructions += base.instructions.last()

        return base.copy(instructions = instructions.toTypedArray(), exceptions = null)
    }

    private fun planner(livenessLimit: Long): FunctionPlanner {
        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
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

    private companion object {
        const val COUNTER = 2
        const val UNINITIALISED = 3
        const val PARAMETER_SLOT = 0
        const val LOOP_COUNTER_SLOT = 2
        const val WRITTEN_FIRST_SLOT = 3
        const val UNSET_LOCAL_SLOT = 2
        const val NO_LIVENESS = 0L
        const val LOOP_DEPTH = 4
        const val REPEATED_READS = 600_000
    }
}
