package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.dex.analysis.DexSizeEstimator
import io.github.charlietap.chasm.compiler.backend.dex.lower.MissingHome
import io.github.charlietap.chasm.compiler.backend.dex.lower.SlotKindConflict
import io.github.charlietap.chasm.compiler.backend.function.AggregatePlanner
import io.github.charlietap.chasm.compiler.backend.function.CallPlanner
import io.github.charlietap.chasm.compiler.backend.function.CatchPlanner
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.EdgeTransfersBuilder
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.LivenessSolver
import io.github.charlietap.chasm.compiler.backend.function.MAX_LIVENESS_WORDS
import io.github.charlietap.chasm.compiler.backend.function.MemoryAccessPlanner
import io.github.charlietap.chasm.compiler.backend.function.SlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.FunctionShaper
import io.github.charlietap.chasm.compiler.backend.shape.MeasuredCutSizes
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.OwnerChunkCompletion
import io.github.charlietap.chasm.compiler.backend.shape.ShapeEvent
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.DexMethod
import io.github.charlietap.dexter.DexType
import io.github.charlietap.dexter.Dexter
import io.github.charlietap.dexter.DexterMethodTooLargeException
import io.github.charlietap.dexter.MemberAccess
import io.github.charlietap.dexter.Reg
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DexFunctionEmitterTest {

    private val module = decodeModule(fixture("routes"))
    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private lateinit var file: DexFile

    @Test
    fun `a function whose inline form fits is kept whole with inline accesses`() {

        val ledger = RecordingLedger()

        val (generated, outcome) = shape(code.functions[HELPER]) { lowering, builder -> shaper(lowering, builder, ledger = ledger) }

        assertEquals(1, outcome.methods.size)
        assertTrue(INLINE_LOAD in methodSmali(generated, HELPER))
        assertEquals(listOf(ShapeEvent.KeptWhole), ledger.events)
    }

    @Test
    fun `a function heavy in reference instructions lowers whole`() {

        val (_, outcome) = shape(code.functions[STRUCT_READS]) { lowering, builder -> shaper(lowering, builder) }

        assertEquals(1, outcome.methods.size)
    }

    @Test
    fun `a pinned function whose inline form completes over the limit is kept whole in helper form with one slot kind analysis`() {

        val flows = ArrayList<SlotKindFlow>()
        val ledger = RecordingLedger()

        val (generated, outcome) = shape(code.functions[PINNED_HELPER]) { lowering, builder ->
            shaper(lowering, builder, planner = planner(lowering, recording(flows)), ledger = ledger)
        }

        assertEquals(1, flows.size)
        assertEquals(1, outcome.methods.size)
        assertFalse(INLINE_LOAD in methodSmali(generated, PINNED_HELPER))
        assertEquals(listOf(ShapeEvent.CompletedOverLimit, ShapeEvent.KeptWithHelperMemory), ledger.events)
    }

    @Test
    fun `a pinned function too large in both forms computes its slot kinds once through to the split`() {

        val module = decodeModule(fixture("routes_eh"))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val flows = ArrayList<SlotKindFlow>()

        val (generated, outcome) = shape(code.functions[PINNED_SPLIT], module, code) { lowering, builder ->
            shaper(lowering, builder, planner = planner(lowering, recording(flows)))
        }

        assertEquals(1, flows.size)
        val chunkSites = outcome.sites
        assertTrue(chunkSites.size > 1)
        val names = methodNames(generated)
        chunkSites.indices.forEach { chunk -> assertTrue("f$PINNED_SPLIT\$c$chunk" in names) }
    }

    @Test
    fun `a slot kind conflict found while emitting chunks rejects the function`() {

        val lowering = DexWorkerState(module, code, FORCED, ModuleDeclarationsFactory(module))
        val function = code.functions[FRAME]

        lower(lowering, function) { builder ->
            val chunkEmitter = DexChunkEmitter(lowering, builder, lowering.profile.limits, lowering.codeClass(function.index), lowering.constants)
            var calls = 0
            val conflicting = ChunkEmitter { analysis, homes, planned, continuations ->
                calls++
                if (calls == 2) {
                    throw SlotKindConflict(0, SlotKindFlow.CONFLICT_NARROW, planned.start)
                }
                chunkEmitter.emit(analysis, homes, planned, continuations)
            }

            val outcome = assertIs<FunctionOutcome.Rejected>(shaper(lowering, builder, chunkEmitter = conflicting).shape(function))
            assertTrue(outcome.reason.startsWith("f$FRAME: slot 0 at "), outcome.reason)
            assertEquals(2, calls)
        }
    }

    @Test
    fun `a missing home found while emitting chunks rejects the function`() {

        val lowering = DexWorkerState(module, code, FORCED, ModuleDeclarationsFactory(module))
        val function = code.functions[FRAME]

        lower(lowering, function) { builder ->
            val missing = ChunkEmitter { _, homes, planned, _ ->
                assertNotNull(homes)
                throw MissingHome(0, SlotKindFlow.INT, planned.start)
            }

            val outcome = assertIs<FunctionOutcome.Rejected>(shaper(lowering, builder, chunkEmitter = missing).shape(function))
            assertEquals("f$FRAME: managed references need register homes: slot 0 has no home of kind ${SlotKindFlow.INT} at 0", outcome.reason)
        }
    }

    @Test
    fun `a dispatcher at its ceiling rejects the function with its chunk count`() {

        val lowering = DexWorkerState(module, code, FORCED, ModuleDeclarationsFactory(module))
        val function = code.functions[FRAME]
        val limits = limits(dispatcher = TINY_DISPATCHER)

        lower(lowering, function) { builder ->
            val outcome = assertIs<FunctionOutcome.Rejected>(shaper(lowering, builder, limits = limits).shape(function))
            assertTrue(outcome.reason.startsWith("function needs "), outcome.reason)
            assertTrue(outcome.reason.endsWith(" chunks, more than one dispatcher holds"), outcome.reason)
        }
    }

    @Test
    fun `a whole attempt over the home limit is refused and split without keeping a method`() {

        val ledger = RecordingLedger()

        val (_, outcome) = shape(code.functions[STRUCT_READS]) { lowering, builder -> shaper(lowering, builder, limits = limits(homes = 1), ledger = ledger) }

        assertEquals(listOf(ShapeEvent.Refused, ShapeEvent.Split), ledger.events)
        assertTrue(outcome.sites.size > 1)
    }

    @Test
    fun `a whole attempt that passes the guard inside the prologue splits from the estimate`() {

        val ledger = RecordingLedger()

        val (_, outcome) = shape(code.functions[FRAME]) { lowering, builder -> shaper(lowering, builder, limits = limits(guard = PROLOGUE_GUARD), ledger = ledger) }

        assertEquals(listOf(ShapeEvent.AbortedAtGuard, ShapeEvent.Split), ledger.events.take(2))
        assertTrue(outcome.methods.size > 1)
    }

    @Test
    fun `a jump table function finishing just over the limit and one estimated past the guard are split and keep no whole method`() {

        val module = decodeModule(fixture("jump_tables"))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val overLimit = RecordingLedger()
        val overGuard = RecordingLedger()

        val (_, limited) = shape(code.functions[OVER_LIMIT], module, code) { lowering, builder -> shaper(lowering, builder, ledger = overLimit) }
        val (_, guarded) = shape(code.functions[OVER_GUARD], module, code) { lowering, builder -> shaper(lowering, builder, ledger = overGuard) }

        assertTrue(limited.sites.size > 1)
        assertTrue(guarded.sites.size > 1)
        assertEquals(listOf(ShapeEvent.CompletedOverLimit, ShapeEvent.Split), overLimit.events.take(2))
        assertEquals(listOf(ShapeEvent.Skipped, ShapeEvent.Split), overGuard.events.take(2))
        assertFalse(ShapeEvent.KeptWhole in overLimit.events + overGuard.events)
    }

    @Test
    fun `a chunk cut again after its siblings were emitted keeps every other chunk and names the new part by the next ordinal`() {

        val module = decodeModule(fixture("late_overflow"))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val lowering = DexWorkerState(module, code, DexOptions(byteArrayBaseOffset = 16L, splitInstructions = LATE_SPLIT, overflowingChunks = setOf(LATE_OVERFLOW)), ModuleDeclarationsFactory(module))
        val function = code.functions.first()
        val ledger = RecordingLedger()

        var outcome: FunctionOutcome? = null
        val generated = lower(lowering, function) { builder -> outcome = ShapingFunctionLowerer(NoChunkHelpers(), ledger).lower(lowering, function, file, builder) }

        assertEquals(5, assertIs<FunctionOutcome.Emitted>(outcome).sites.size)
        assertEquals(1, ledger.events.count { event -> event == ShapeEvent.ChunkCutAgain })
        val names = methodNames(generated)
        (0 until 5).forEach { ordinal -> assertTrue("f0\$c$ordinal" in names, "f0\$c$ordinal") }
    }

    @Test
    fun `every join of mixed slot kinds lowers whole and under forced cuts`() {
        assertLowersWholeAndUnderForcedCuts("slot_kinds")
    }

    @Test
    fun `every exception liveness shape lowers whole and under forced cuts`() {
        assertLowersWholeAndUnderForcedCuts("exception_liveness")
    }

    @Test
    fun `chunks above the liveness limit still solve their own range for reloads`() {

        val handlers = decodeModule(fixture("exception_liveness"))
        val handlersCode = ModuleCompiler(handlers).getOrThrow { error -> IllegalStateException(error.toString()) }
        val lowering = DexWorkerState(handlers, handlersCode, FORCED, ModuleDeclarationsFactory(handlers))
        val planner = planner(lowering, DataflowSlotKindAnalyzer(), livenessLimit = 0L)
        val function = handlersCode.functions.first { candidate -> candidate.exceptions != null }
        val chunks = ArrayList<SplitChunk>()
        var frameSlots = 0

        lower(lowering, function) { builder ->
            val chunkEmitter = DexChunkEmitter(lowering, builder, lowering.profile.limits, lowering.codeClass(function.index), lowering.constants)
            val recording = ChunkEmitter { analysis, homes, planned, continuations ->
                assertNull(analysis.facts.plan.liveness())
                frameSlots = analysis.facts.plan.frame.frameSlots
                chunkEmitter.emit(analysis, homes, planned, continuations)?.also { chunk -> chunks += chunk }
            }
            assertIs<FunctionOutcome.Emitted>(shaper(lowering, builder, planner = planner, chunkEmitter = recording).shape(function))
        }

        assertTrue(chunks.size > 1)
        assertTrue(chunks.any { chunk -> chunk.chunk.paths.loads.any { slots -> slots.size < frameSlots } })
    }

    @Test
    fun `a packed switch whose payload ends between the limit and the guard assembles to its final size`() {

        val file = Dexter().beginFile()
        val builder = file.addClass(ClassType("LSwitches;"), DexType.Object)
        val method = DexMethod(ClassType("LSwitches;"), "between", DexType.Void, listOf(DexType.Int))
        val body = builder.beginStaticMethod(method, SWITCH_REGISTERS, MemberAccess.Public, GUARD)

        val labels = body.labels(BETWEEN_TARGETS)
        val table = body.labelTable(0, BETWEEN_TARGETS, labels[0])
        (0 until BETWEEN_TARGETS).forEach { index -> table[index] = labels[index] }
        body.packedSwitch(Reg(0), table)
        val written = body.codeUnits
        (0 until BETWEEN_TARGETS).forEach { index ->
            body.bind(labels[index])
            body.returnVoid()
        }
        body.returnVoid()
        body.assemble()

        assertTrue(written > METHOD_LIMIT)
        assertTrue(body.codeUnits in METHOD_LIMIT + 1..GUARD, "${body.codeUnits}")
        assertTrue(body.codeUnits >= written)
        body.finish()
    }

    @Test
    fun `a packed switch whose payload passes the guard aborts at the switch`() {

        val file = Dexter().beginFile()
        val builder = file.addClass(ClassType("LSwitches;"), DexType.Object)
        val method = DexMethod(ClassType("LSwitches;"), "over", DexType.Void, listOf(DexType.Int))
        val body = builder.beginStaticMethod(method, SWITCH_REGISTERS, MemberAccess.Public, GUARD)
        val labels = body.labels(OVER_TARGETS)
        val table = body.labelTable(0, OVER_TARGETS, labels[0])
        (0 until OVER_TARGETS).forEach { index -> table[index] = labels[index] }

        assertFailsWith<DexterMethodTooLargeException> {
            body.packedSwitch(Reg(0), table)
        }
    }

    private fun assertLowersWholeAndUnderForcedCuts(name: String) {

        val module = decodeModule(fixture(name))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

        listOf(null, 1, 3).forEach { split ->
            val lowered = lower(module, code, DexOptions(byteArrayBaseOffset = 16L, splitInstructions = split))
            assertTrue(lowered.dex.isNotEmpty(), "$name split $split")
        }
    }

    private fun shaper(
        lowering: DexWorkerState,
        builder: ClassBuilder,
        limits: MethodLimits = lowering.profile.limits,
        planner: FunctionPlanner = lowering.functionPlanner,
        chunkEmitter: ChunkEmitter? = null,
        ledger: ShapeLedger = RecordingLedger(),
    ): FunctionShaper<DexFragment> {

        val forced = lowering.options.splitInstructions
        val chunkPlanner = ChunkPlanner(limits, DexChunkNames(lowering), ChunkFramePlanner(limits, lowering.summarizer), forced)

        return FunctionShaper(
            planner = planner,
            limits = limits,
            cutSizes = MeasuredCutSizes(),
            policy = DexShapePolicy(limits, forcedSplit = forced != null),
            chunkPlanner = chunkPlanner,
            emitter = DexFunctionEmitter(lowering, limits, BatchOutput(file, builder), RegisterHomesAssigner(), chunkEmitters(lowering, limits, chunkEmitter)),
            completion = OwnerChunkCompletion(chunkPlanner, NoChunkHelpers(), ledger),
            ledger = ledger,
            recordsSites = lowering.options.stacktraces,
        )
    }

    private fun chunkEmitters(
        lowering: DexWorkerState,
        limits: MethodLimits,
        chunkEmitter: ChunkEmitter?,
    ): ChunkEmitterFactory {
        return if (chunkEmitter == null) DexChunkEmitters(lowering, limits) else ChunkEmitterFactory { _, _, _ -> chunkEmitter }
    }

    private fun planner(
        lowering: DexWorkerState,
        slotKinds: SlotKindAnalyzer,
        livenessLimit: Long = MAX_LIVENESS_WORDS,
    ): FunctionPlanner {
        return FunctionPlanner(
            spaces = lowering.declarations,
            usesExceptions = lowering.effects.usesExceptions,
            memoryMode = lowering.profile.memory,
            slotKinds = slotKinds,
            callPlanner = CallPlanner(lowering.declarations, lowering.effects, lowering.plan.signatures.ids, elidesDeadRefresh = false),
            catchPlanner = CatchPlanner(lowering.declarations),
            memoryAccessPlanner = MemoryAccessPlanner(lowering.declarations),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(lowering.declarations),
            livenessSolver = LivenessSolver(livenessLimit),
            sizeEstimator = DexSizeEstimator(lowering),
            workspace = FunctionWorkspace(),
        )
    }

    private fun limits(
        dispatcher: Int = DEX_METHOD_LIMITS.dispatcher,
        homes: Int = DEX_METHOD_LIMITS.homes,
        guard: Int = DEX_METHOD_LIMITS.guard,
    ): MethodLimits {
        return MethodLimits(
            method = DEX_METHOD_LIMITS.method,
            chunk = DEX_METHOD_LIMITS.chunk,
            chunkOverhead = DEX_METHOD_LIMITS.chunkOverhead,
            chunkInstructions = DEX_METHOD_LIMITS.chunkInstructions,
            chunkGroupInstructions = DEX_METHOD_LIMITS.chunkGroupInstructions,
            chunkTableExits = DEX_METHOD_LIMITS.chunkTableExits,
            dispatcher = dispatcher,
            homes = homes,
            frame = DEX_METHOD_LIMITS.frame,
            guard = guard,
        )
    }

    private fun recording(flows: MutableList<SlotKindFlow>): SlotKindAnalyzer {
        return SlotKindAnalyzer { function, table, frame, initialised, edges ->
            DataflowSlotKindAnalyzer().analyze(function, table, frame, initialised, edges).also { flow -> flows += flow }
        }
    }

    private fun shape(
        function: CirFunction,
        module: Module = this.module,
        code: CirModule = this.code,
        shaper: (DexWorkerState, ClassBuilder) -> FunctionShaper<DexFragment>,
    ): Pair<ByteArray, FunctionOutcome.Emitted> {

        val lowering = DexWorkerState(module, code, OPTIONS, ModuleDeclarationsFactory(module))
        lateinit var outcome: FunctionOutcome.Emitted
        val generated = lower(lowering, function) { builder -> outcome = assertIs<FunctionOutcome.Emitted>(shaper(lowering, builder).shape(function)) }

        return generated to outcome
    }

    private fun lower(
        lowering: DexWorkerState,
        function: CirFunction,
        block: (ClassBuilder) -> Unit,
    ): ByteArray {

        file = Dexter().beginFile()
        val builder = lowering.codeClassBuilder(file, lowering.codeClass(function.index))
        block(builder)

        return file.finish()
    }

    private fun methodNames(dex: ByteArray): Set<String> {
        return DexBackedDexFile(Opcodes.forApi(MIN_API), dex).classes.flatMap { type -> type.methods.map { method -> method.name } }.toSet()
    }

    private fun methodSmali(
        dex: ByteArray,
        function: Int,
    ): String {

        val smali = renderSmali(listOf(dex))
        val start = smali.indexOf(".method public static f$function(")
        check(start >= 0) { "f$function is missing" }

        return smali.substring(start, smali.indexOf(".end method", start))
    }

    private class RecordingLedger : ShapeLedger {

        val events = ArrayList<ShapeEvent>()

        override fun record(
            function: FunctionIndex,
            event: ShapeEvent,
            size: Int,
        ) {
            events += event
        }
    }

    private companion object {
        const val FRAME = 0
        const val HELPER = 1
        const val PINNED_HELPER = 2
        const val PINNED_SPLIT = 3
        const val STRUCT_READS = 4
        const val OVER_LIMIT = 0
        const val OVER_GUARD = 1
        const val LATE_SPLIT = 8
        const val LATE_OVERFLOW = 2
        const val METHOD_LIMIT = 10_000
        const val GUARD = 20_000
        const val TINY_DISPATCHER = 20
        const val PROLOGUE_GUARD = 2
        const val SWITCH_REGISTERS = 1
        const val BETWEEN_TARGETS = 6_000
        const val OVER_TARGETS = 11_000
        const val INLINE_LOAD = "Lsun/misc/Unsafe;->getInt"
        val OPTIONS = DexOptions(byteArrayBaseOffset = 16L)
        val FORCED = DexOptions(byteArrayBaseOffset = 16L, splitInstructions = 1)
    }
}
