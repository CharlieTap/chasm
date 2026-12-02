package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChunkFrameHeldTest {

    @Test
    fun `chunk frames hold every home the step 7 probe recorded on the DEX fixtures`() {

        val records = checkNotNull(javaClass.classLoader.getResourceAsStream("chunk_frames/probe_held.txt")) { "missing probe record" }
            .bufferedReader().readLines().filter { line -> line.isNotBlank() }
        assertTrue(records.isNotEmpty())

        records.groupBy { record -> record.split(' ')[1] }.forEach { (name, lines) ->
            val module = decodeModule(fixture(name))
            val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
            val lowering = DexWorkerState(module, code, DexOptions(byteArrayBaseOffset = 16L, splitInstructions = PROBE_SPLIT), ModuleDeclarationsFactory(module))
            val frames = ChunkFramePlanner(lowering.profile.limits, lowering.summarizer)

            lines.forEach { line ->
                val fields = line.split(' ')
                val function = code.functions.single { candidate -> "f${candidate.index.index}" == fields[2] }
                val (start, end) = fields[3].split('-').map(String::toInt)
                val recorded = fields[4].split(',').map(String::toInt)
                val frame = frames.frame(lowering.functionPlanner.plan(function), start, end, intArrayOf(start))

                recorded.forEachIndexed { slot, homes ->
                    assertEquals(homes, frame.held[slot].toInt() and homes, "$line slot $slot")
                }
            }
        }
    }

    @Test
    fun `every fixture lowers under forced cuts at every window`() {

        FIXTURES.forEach { name ->
            val module = decodeModule(fixture(name))
            val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
            (1..WINDOWS).forEach { window ->
                val lowered = lower(module, code, DexOptions(byteArrayBaseOffset = 16L, splitInstructions = window))
                assertTrue(lowered.dex.isNotEmpty(), "$name window $window")
            }
        }
    }

    @Test
    fun `chunks of a function over the group size are written in their own classes and listed with the module's classes`() {

        val module = decodeModule(fixture("jump_tables"))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

        val lowered = lower(module, code, DexOptions(byteArrayBaseOffset = 16L))

        val defined = lowered.dex.flatMap { dex -> DexBackedDexFile(Opcodes.forApi(MIN_API), dex).classes.map { type -> type.type } }
        val chunkClasses = defined.filter { type -> "\$Chunks" in type }
        assertTrue(chunkClasses.size > 1, defined.toString())
        chunkClasses.forEach { type -> assertTrue(type.removePrefix("L").removeSuffix(";").replace('/', '.') in lowered.classes, "$type listed in ${lowered.classes}") }
    }

    @Test
    fun `reads of pinned slots hold the pinned home and reads of unsettled slots hold every numeric home`() {

        var pinned = 0
        READ_FIXTURES.forEach { name ->
            val module = decodeModule(fixture(name))
            val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
            val lowering = DexWorkerState(module, code, DexOptions(byteArrayBaseOffset = 16L), ModuleDeclarationsFactory(module))
            val frames = ChunkFramePlanner(lowering.profile.limits, lowering.summarizer)
            code.functions.forEach { function ->
                val plan = lowering.functionPlanner.plan(function)
                val size = function.instructions.size
                for (start in 0 until size step READ_WINDOW) {
                    val end = minOf(size, start + READ_WINDOW)
                    val frame = frames.frame(plan, start, end, intArrayOf(start))
                    val reads = ReadKinds(plan, start, end)
                    reads.forEach { slot, kind ->
                        val kinds = plan.kinds(FrameEntry.Restored)
                        val held = frame.held[slot].toInt()
                        val pin = kinds.pin(slot)
                        val numeric = kinds.homeMask(slot) and SlotKindFlow.homeBit(SlotKindFlow.OBJECT).inv()
                        when {
                            kind == SlotKindFlow.OBJECT -> Unit
                            pin != SlotKindFlow.UNDEFINED -> {
                                pinned++
                                assertEquals(SlotKindFlow.homeBit(pin), held and SlotKindFlow.homeBit(pin), "f${function.index.index} slot $slot")
                            }
                            SlotKindFlow.definite(kind) -> assertEquals(SlotKindFlow.homeBit(kind), held and SlotKindFlow.homeBit(kind), "f${function.index.index} slot $slot")
                            kind < SlotKindFlow.CONFLICT_NARROW && numeric != 0 -> assertEquals(numeric, held and numeric, "f${function.index.index} slot $slot")
                        }
                    }
                }
            }
        }

        assertTrue(pinned > 0, "no pinned read")
    }

    private class ReadKinds(
        private val plan: FunctionPlan,
        private val start: Int,
        private val end: Int,
    ) {

        fun forEach(visit: (slot: Int, kind: Byte) -> Unit) {

            val kinds = plan.kinds(FrameEntry.Restored)
            val state = ByteArray(plan.frame.frameSlots).also(kinds::initialKinds)
            val reads = plan.table.reads
            for (position in start until end) {
                if (position == start || kinds.leader(position)) {
                    kinds.before(position, state)
                }
                if (kinds.reached(position) && plan.function.instructions[position] !is AdminInstruction.CopySlotSequence) {
                    for (index in reads.start[position] until reads.end(position)) {
                        visit(reads.slots[index], state[reads.slots[index]])
                    }
                }
                kinds.advance(position, state)
            }
        }
    }

    private companion object {
        const val PROBE_SPLIT = 3
        const val WINDOWS = 8
        val FIXTURES = listOf("slot_kinds", "exception_liveness", "late_overflow")
        const val READ_WINDOW = 3
        val READ_FIXTURES = listOf("slot_kinds", "exception_liveness", "late_overflow", "routes", "liveness", "restart")
    }
}
