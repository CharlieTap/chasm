package io.github.charlietap.chasm.compiler.backend.dex

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ExceptionCatch
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.compiler.backend.dex.lower.RegisterHomes
import io.github.charlietap.chasm.compiler.backend.dex.lower.SlotKindCursor
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SlotKindFlowTest {

    private val module = decodeModule(fixture("slot_kinds"))
    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
    private val lowering = DexWorkerState(module, code, DexOptions(), ModuleDeclarationsFactory(module))

    private val exceptionModule = decodeModule(fixture("exception_liveness"))
    private val exceptionCode = ModuleCompiler(exceptionModule).getOrThrow { error -> IllegalStateException(error.toString()) }
    private val exceptionLowering = DexWorkerState(exceptionModule, exceptionCode, DexOptions(), ModuleDeclarationsFactory(exceptionModule))

    @Test
    fun `a slot written as an int on both paths reads as an int where they join, though it held a float before`() {

        val flow = flow(MERGE)

        assertEquals(SlotKindFlow.FLOAT, flow.written(1, 3))
        assertEquals(SlotKindFlow.INT, flow.kindBefore(MERGE, 6, 3))
        assertTrue(flow.tracks(3))
        assertEquals(homes(SlotKindFlow.INT, SlotKindFlow.FLOAT), flow.homeMask(3))
    }

    @Test
    fun `a select of a float and a narrow immediate writes a float over the int condition`() {

        val flow = flow(SELECT)

        assertEquals(SlotKindFlow.FLOAT, flow.written(1, 0))
        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(SELECT, 2, 0))
        assertEquals(homes(SlotKindFlow.INT, SlotKindFlow.FLOAT), flow.homeMask(0))
    }

    @Test
    fun `each destination of a sequence copy takes the kind of its own source`() {

        val flow = flow(COPIES)

        assertEquals(SlotKindFlow.INT, flow.written(1, 3))
        assertEquals(SlotKindFlow.DOUBLE, flow.written(1, 4))
        assertEquals(homes(SlotKindFlow.INT), flow.homeMask(3))
        assertEquals(homes(SlotKindFlow.DOUBLE), flow.homeMask(4))
    }

    @Test
    fun `a conditional copy changes the destination kind only on the branch`() {

        val flow = flow(CONDITIONAL)

        assertEquals(SlotKindFlow.LONG, flow.written(3, 4))
        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(CONDITIONAL, 4, 4))
        assertEquals(SlotKindFlow.LONG, flow.kindBefore(CONDITIONAL, 5, 4))
        assertEquals(homes(SlotKindFlow.LONG, SlotKindFlow.FLOAT), flow.homeMask(4))
    }

    @Test
    fun `a branch on a constant that is never taken carries no kinds to its target`() {

        val base = code.functions[CONDITIONAL]
        val instructions = base.instructions.copyOf()
        instructions[3] = AdminInstruction.JumpIfI(operand = 0, target = InstructionIndex(5))
        val flow = analyze(base.copy(instructions = instructions))

        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(CONDITIONAL, 4, 4))
        assertEquals(SlotKindFlow.LONG, flow.kindBefore(CONDITIONAL, 5, 4))
    }

    @Test
    fun `a conditional copy on a constant that is always taken does not flow past the branch`() {

        val base = code.functions[CONDITIONAL]
        val instructions = base.instructions.copyOf()
        instructions[3] = AdminInstruction.JumpIfCopyI(operand = 1, sourceSlot = 5, destinationSlot = 4, target = InstructionIndex(5))
        val flow = analyze(base.copy(instructions = instructions))

        assertFalse(flow.reached(4))
        assertEquals(SlotKindFlow.LONG, flow.kindBefore(CONDITIONAL, 5, 4))
    }

    @Test
    fun `a conditional copy on a constant that is never taken leaves the destination's kind alone`() {

        val base = code.functions[CONDITIONAL]
        val instructions = base.instructions.copyOf()
        instructions[3] = AdminInstruction.JumpIfCopyI(operand = 0, sourceSlot = 5, destinationSlot = 4, target = InstructionIndex(5))
        instructions[4] = base.instructions[1]
        val flow = analyze(base.copy(instructions = instructions))

        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(CONDITIONAL, 4, 4))
        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(CONDITIONAL, 5, 4))
    }

    @Test
    fun `a slot holding a long on one path and a double on the other is pinned to a long home`() {

        val flow = flow(CONFLICT)

        assertEquals(SlotKindFlow.CONFLICT_WIDE, flow.kindBefore(CONFLICT, 6, 4))
        assertEquals(SlotKindFlow.LONG, flow.pin(4))
        assertEquals(SlotKindFlow.LONG, flow.pin(1))
        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(2))
        assertEquals(homes(SlotKindFlow.LONG), flow.homeMask(4))
        assertEquals(homes(SlotKindFlow.LONG), flow.homeMask(1))
    }

    @Test
    fun `a self tail call writes its parameters with their declared kinds`() {

        val flow = flow(RESTART)

        assertEquals(SlotKindFlow.INT, flow.written(3, 0))
        assertEquals(SlotKindFlow.FLOAT, flow.written(3, 1))
    }

    @Test
    fun `an i64 payload reaches its handler as a long`() {

        val flow = flow(PAYLOAD)

        assertTrue(flow.tracks(2))
        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(PAYLOAD, 3, 2))
        assertEquals(SlotKindFlow.LONG, flow.kindBefore(PAYLOAD, 7, 2))
        assertEquals(homes(SlotKindFlow.LONG, SlotKindFlow.FLOAT), flow.homeMask(2))
    }

    @Test
    fun `an int payload whose label is also reached by falling through reads as an int where they join`() {

        val flow = flow(PAYLOAD_FALLTHROUGH)
        val handler = handler(PAYLOAD_FALLTHROUGH)
        val slot = handler.payloadSlots.single()

        assertEquals(SlotKindFlow.INT, flow.kindBefore(PAYLOAD_FALLTHROUGH, handler.target.index, slot))
        assertEquals(homes(SlotKindFlow.INT), flow.homeMask(slot))
        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(slot))
    }

    @Test
    fun `a float payload whose label is also reached by a branch reads as a float where they join`() {

        val flow = flow(PAYLOAD_BRANCH)
        val handler = handler(PAYLOAD_BRANCH)
        val slot = handler.payloadSlots.single()

        assertEquals(SlotKindFlow.FLOAT, flow.kindBefore(PAYLOAD_BRANCH, handler.target.index, slot))
        assertEquals(homes(SlotKindFlow.FLOAT), flow.homeMask(slot))
        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(slot))
    }

    @Test
    fun `register homes read the analysed pins and homes and are reused only for the same initialised slots`() {

        val flow = flow(CONDITIONAL)
        val initialised = BooleanArray(frameSlots(CONDITIONAL)) { true }
        val homes = RegisterHomes(flow, initialised)

        assertTrue(homes.reusableFor(initialised))
        assertFalse(homes.reusableFor(BooleanArray(initialised.size)))
        assertEquals(flow.pin(4), homes.pin(4))
        assertEquals(flow.homeMask(4), homes.mask(4))
    }

    @Test
    fun `every home the cursor resolves for a read, a write or a delivery is one the flow allows`() {

        listOf(code, exceptionCode).forEach { module ->
            module.functions.forEach { function -> assertHomesContainResolved(function) }
        }
    }

    @Test
    fun `a narrow join of raw bits and a float is pinned to an int home before any emission`() {

        listOf(BITS_FIRST, BITS_LAST, UNKNOWN_READ, LOOP_CARRIED).forEach { function ->
            assertEquals(listOf(SlotKindFlow.INT), pins(function), "f$function")
        }
    }

    @Test
    fun `a wide join of raw bits and a double is pinned to a long home before any emission`() {

        listOf(WIDE_BITS_FIRST, WIDE_BITS_LAST).forEach { function ->
            assertEquals(listOf(SlotKindFlow.LONG), pins(function), "f$function")
        }
    }

    @Test
    fun `the float payload of the pinned payload fixture is delivered into a slot pinned to an int home`() {

        val function = exceptionCode.functions[PINNED_PAYLOAD]
        val handler = checkNotNull(function.exceptions).regions.single().catches.single()
        val flow = exceptionLowering.functionPlanner.plan(function).kinds(FrameEntry.Restored)

        assertEquals(SlotKindFlow.INT, flow.pin(handler.payloadSlots.single()))
    }

    @Test
    fun `the pinned object fixture pins a slot that also has a reference home`() {

        val plan = lowering.functionPlanner.plan(code.functions[PINNED_OBJECT])
        val flow = plan.kinds(FrameEntry.Restored)

        assertTrue(
            (0 until plan.frame.frameSlots).any { slot ->
                flow.pin(slot) != SlotKindFlow.UNDEFINED && flow.homeMask(slot) and SlotKindFlow.homeBit(SlotKindFlow.OBJECT) != 0
            },
        )
    }

    @Test
    fun `a definite kind in a pinned slot may only use the pinned home`() {

        val flow = flow(CONFLICT)

        assertEquals(SlotKindFlow.homeBit(SlotKindFlow.LONG), flow.homes(4, SlotKindFlow.DOUBLE))
        assertEquals(flow.homeMask(4), flow.homes(4, SlotKindFlow.CONFLICT_WIDE))
        assertEquals(SlotKindFlow.homeBit(SlotKindFlow.OBJECT), flow.homes(4, SlotKindFlow.OBJECT))
    }

    @Test
    fun `a definite kind in an unpinned slot uses its own home and an indefinite one any of the slot's homes`() {

        val flow = flow(MERGE)

        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(3))
        assertEquals(SlotKindFlow.homeBit(SlotKindFlow.FLOAT), flow.homes(3, SlotKindFlow.FLOAT))
        assertEquals(flow.homeMask(3), flow.homes(3, SlotKindFlow.ANY_NARROW))
    }

    @Test
    fun `each link of a descending chain of backward jumps merges the kinds its neighbours write`() {

        val chain = chain()
        val flow = analyze(chain)
        val slot = chain.frame.frameSlots - 1
        val state = ByteArray(chain.frame.frameSlots)

        val before = chain.instructions.indices.map { position ->

            flow.initialKinds(state)
            flow.before(position, state)

            state[slot]
        }

        assertEquals(
            listOf(
                SlotKindFlow.ANY_NARROW,
                SlotKindFlow.FLOAT,
                SlotKindFlow.LONG,
                SlotKindFlow.CONFLICT,
                SlotKindFlow.FLOAT,
                SlotKindFlow.CONFLICT,
                SlotKindFlow.INT,
                SlotKindFlow.CONFLICT_NARROW,
                SlotKindFlow.LONG,
                SlotKindFlow.CONFLICT,
                SlotKindFlow.FLOAT,
                SlotKindFlow.CONFLICT,
                SlotKindFlow.INT,
                SlotKindFlow.CONFLICT_NARROW,
                SlotKindFlow.LONG,
                SlotKindFlow.LONG,
                SlotKindFlow.FLOAT,
                SlotKindFlow.CONFLICT,
            ),
            before,
        )
        assertEquals(
            listOf(
                SlotKindFlow.LONG,
                SlotKindFlow.FLOAT,
                SlotKindFlow.INT,
                SlotKindFlow.LONG,
                SlotKindFlow.FLOAT,
                SlotKindFlow.INT,
                SlotKindFlow.LONG,
                SlotKindFlow.FLOAT,
            ),
            (1..LINKS).map { link -> flow.written(2 * link - 1, slot) },
        )
        assertTrue(flow.tracks(slot))
        assertEquals(homes(SlotKindFlow.LONG, SlotKindFlow.INT, SlotKindFlow.FLOAT), flow.homeMask(slot))
        assertEquals(SlotKindFlow.UNDEFINED, flow.pin(slot))
    }

    private fun chain(): CirFunction {

        val base = code.functions[CONDITIONAL]
        val slot = base.frame.frameSlots
        val exit = 2 * LINKS + 1

        val instructions = ArrayList<Instruction>()
        instructions += AdminInstruction.Jump(InstructionIndex(2 * LINKS - 1))
        for (link in 1..LINKS) {
            instructions += AdminInstruction.CopySlot(sourceSlot = link % 3, destinationSlot = slot)
            instructions += AdminInstruction.JumpIfS(operandSlot = 0, target = InstructionIndex(if (link == 1) exit else 2 * link - 3))
        }
        instructions += base.instructions.last()

        return base.copy(frame = base.frame.copy(frameSlots = slot + 1), instructions = instructions.toTypedArray())
    }

    private fun assertHomesContainResolved(function: CirFunction) {

        val planner = if (function in exceptionCode.functions) exceptionLowering.functionPlanner else lowering.functionPlanner
        val plan = planner.plan(function)
        val flow = plan.kinds(FrameEntry.Restored)
        val cursor = SlotKindCursor(RegisterHomes(flow, plan.initialised(FrameEntry.Restored)), plan.frame.frameSlots)
        val reads = plan.table.reads
        val writes = plan.table.writes
        val name = "f${function.index.index}"

        for (position in function.instructions.indices) {

            if (!cursor.moveTo(position)) {
                continue
            }
            for (index in reads.start[position] until reads.end(position)) {
                val slot = reads.slots[index]
                val kind = cursor.state(slot)
                val natural = naturalKind(kind) ?: continue
                val resolved = cursor.readKind(slot, natural)
                assertContained(flow.homes(slot, kind), resolved, "$name read of slot $slot at $position")
            }
            for (index in writes.start[position] until writes.end(position)) {
                val slot = writes.slots[index]
                val resolved = cursor.writeKind(slot)
                assertContained(flow.homes(slot, flow.written(position, slot)), resolved, "$name write of slot $slot at $position")
            }
            cursor.commit()
        }

        plan.edges.handlers.forEach { handler ->
            handler.payloadSlots.forEachIndexed { field, slot ->
                val kind = handler.payloadKinds[field]
                assertContained(flow.homes(slot, kind), cursor.representation(slot, kind), "$name delivery into slot $slot")
            }
            if (handler.carriesException) {
                val slot = handler.referenceSlot
                assertContained(flow.homes(slot, SlotKindFlow.OBJECT), cursor.representation(slot, SlotKindFlow.OBJECT), "$name delivery of the reference into slot $slot")
            }
        }
    }

    private fun pins(function: Int): List<Byte> {

        val plan = lowering.functionPlanner.plan(code.functions[function])
        val flow = plan.kinds(FrameEntry.Restored)

        return (0 until plan.frame.frameSlots).map(flow::pin).filter { pin -> pin != SlotKindFlow.UNDEFINED }.distinct()
    }

    private fun naturalKind(kind: Byte): Byte? {
        return when {
            SlotKindFlow.definite(kind) -> kind
            kind == SlotKindFlow.ANY_NARROW || kind == SlotKindFlow.CONFLICT_NARROW -> SlotKindFlow.INT
            kind == SlotKindFlow.ANY_WIDE || kind == SlotKindFlow.CONFLICT_WIDE -> SlotKindFlow.LONG
            else -> null
        }
    }

    private fun assertContained(
        homes: Int,
        resolved: Byte,
        message: String,
    ) {
        val used = if (resolved == SlotKindFlow.ANY_NARROW || resolved == SlotKindFlow.ANY_WIDE) homes else SlotKindFlow.homeBit(resolved)
        assertTrue(used != 0 && used and homes == used, "$message resolved to $resolved outside $homes")
    }

    private fun frameSlots(function: Int): Int {
        return lowering.functionPlanner.plan(code.functions[function]).frame.frameSlots
    }

    private fun handler(function: Int): ExceptionCatch {
        return checkNotNull(code.functions[function].exceptions).regions.single().catches.single()
    }

    private fun flow(function: Int): SlotKindFlow {
        return analyze(code.functions[function])
    }

    private fun analyze(function: CirFunction): SlotKindFlow {

        val plan = lowering.functionPlanner.plan(function)

        return DataflowSlotKindAnalyzer().analyze(function, plan.table, plan.frame, BooleanArray(plan.frame.frameSlots) { true }, plan.edges)
    }

    private fun SlotKindFlow.kindBefore(
        function: Int,
        position: Int,
        slot: Int,
    ): Byte {

        val state = ByteArray(frameSlots(function))
        initialKinds(state)
        before(position, state)

        return state[slot]
    }

    private fun homes(vararg kinds: Byte): Int {
        return kinds.fold(0) { mask, kind -> mask or SlotKindFlow.homeBit(kind) }
    }
}

private const val MERGE = 0

private const val SELECT = 1

private const val COPIES = 2

private const val CONDITIONAL = 3

private const val CONFLICT = 4

private const val RESTART = 5

private const val PAYLOAD = 6

private const val PAYLOAD_FALLTHROUGH = 7

private const val PAYLOAD_BRANCH = 8

private const val BITS_FIRST = 10

private const val BITS_LAST = 11

private const val WIDE_BITS_FIRST = 12

private const val WIDE_BITS_LAST = 13

private const val UNKNOWN_READ = 14

private const val LOOP_CARRIED = 15

private const val PINNED_OBJECT = 17

private const val PINNED_PAYLOAD = 10

private const val LINKS = 8
