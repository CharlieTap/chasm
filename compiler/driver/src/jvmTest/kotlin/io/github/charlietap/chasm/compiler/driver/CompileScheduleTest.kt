package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.ClassPlanner
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.module.EntryGroup
import io.github.charlietap.chasm.compiler.backend.module.EntryGrouping
import io.github.charlietap.chasm.compiler.backend.module.EntryLimits
import io.github.charlietap.chasm.compiler.backend.module.EntryPlanner
import io.github.charlietap.chasm.compiler.backend.module.FilePartition
import io.github.charlietap.chasm.compiler.backend.module.FunctionMethods
import io.github.charlietap.chasm.compiler.backend.module.LinkPlanner
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.SignaturePlanner
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlanner
import io.github.charlietap.chasm.compiler.backend.shape.BatchLimits
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.FunctionOutcomes
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.TrapSiteResolver
import io.github.charlietap.chasm.compiler.backend.target.UnitOutcomes
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.chasm.compiler.frontend.CompilationError
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import java.util.Collections
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CompileScheduleTest {

    private val module = decode(manyFunctions(FUNCTIONS))

    private val spaces = ModuleIndexSpaces(module)

    private val referenceTests = ReferenceTests(module.definedTypes)

    @Test
    fun `each prepared function is summarised as a serial summariser summarises it`() {

        val prepared = prepare(module, TypeEmitter()).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val serial = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val summarizer = FunctionSummarizer(spaces, referenceTests)

        assertEquals(serial.functions, prepared.code.functions)
        serial.functions.forEachIndexed { index, function ->
            val expected = summarizer.summarize(function)
            val actual = prepared.summaries[index]
            assertEquals(expected.callees.toList(), actual.callees.toList())
            assertEquals(expected.referenced.toList(), actual.referenced.toList())
            assertEquals(expected.bridged.toList(), actual.bridged.toList())
        }
    }

    @Test
    fun `every unit is written once and one worker merges what several do`() {

        val plan = plan()
        val serial = FakeBackend()
        val parallel = FakeBackend()

        val first = runBlocking { CompileSchedule(SerialTaskExecutor(), SilentShapeLedger(), serial).emit(plan, FakeTrapSiteResolver()) }.getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val second = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), parallel).emit(plan, FakeTrapSiteResolver()) }.getOrThrow { failure -> IllegalStateException(failure.toString()) }

        assertEquals(plan.classes.units.map { unit -> unit.batches.first }, parallel.written.sorted())
        assertEquals(plan.classes.units.map { unit -> unit.batches.first }, serial.written.sorted())
        assertEquals(first.units.map { unit -> unit.unit.batches }, second.units.map { unit -> unit.unit.batches })
        assertTrue(parallel.threads.size > 1, "workers: ${parallel.threads.size}")
    }

    @Test
    fun `a failing unit reports the earliest batch whichever worker reaches it first`() {

        val plan = plan()
        val failing = plan.classes.units.drop(1).map { unit -> unit.batches.first }.toSet()

        val failure = runCatching {
            runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), FakeBackend(failing = failing)).emit(plan, FakeTrapSiteResolver()) }
        }.exceptionOrNull()

        assertEquals("unit ${failing.min()}", failure?.message)
    }

    @Test
    fun `rejections from several units are all reported`() {

        val plan = plan()
        val rejecting = plan.classes.units.map { unit -> unit.batches.first }.filter { batch -> batch % 2 == 0 }.toSet()

        val outcomes = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), FakeBackend(rejecting = rejecting)).emit(plan, FakeTrapSiteResolver()) }
            .getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val expected = rejecting.flatMap { batch -> plan.classes.batches[batch].map { function -> function.index.index } }.sorted()
        assertEquals(expected, outcomes.rejected().keys.sorted())
    }

    @Test
    fun `a unit too large ends the emission with the first one in batch order`() {

        val plan = plan()
        val large = plan.classes.units.drop(1).map { unit -> unit.batches.first }.toSet()

        val failure = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), FakeBackend(large = large)).emit(plan, FakeTrapSiteResolver()) }.getError()

        assertEquals("too large ${large.min()}", assertIs<CompileFailure.OutputTooLarge>(failure).message)
    }

    @Test
    fun `every entry group is built once beside the units and merged in group order`() {

        val plan = plan()
        val backend = FakeBackend()

        val outcomes = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), backend).emit(plan, FakeTrapSiteResolver()) }
            .getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val numbers = plan.entries.groups.map { group -> group.number }
        assertTrue(numbers.isNotEmpty())
        assertEquals(numbers.sorted(), backend.moduleEmitter.entries.sorted())
        assertEquals(numbers.map { number -> "entry $number" }, outcomes.entries.flatMap { entry -> entry.generated })
        assertEquals(listOf("signatures"), outcomes.signatures.generated)
    }

    @Test
    fun `a signatures task too large ends the emission before any unit is written`() {

        val backend = FakeBackend(largeSignatures = true)

        val failure = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), backend).emit(plan(), FakeTrapSiteResolver()) }.getError()

        assertEquals("signatures", assertIs<CompileFailure.OutputTooLarge>(failure).message)
        assertTrue(backend.written.isEmpty())
    }

    @Test
    fun `an entry group too large ends the emission with output too large`() {

        val plan = plan()
        val large = plan.entries.groups.first().number

        val failure = runBlocking { CompileSchedule(ThreadTaskExecutor(), SilentShapeLedger(), FakeBackend(largeEntry = large)).emit(plan, FakeTrapSiteResolver()) }.getError()

        assertEquals("entry $large", assertIs<CompileFailure.OutputTooLarge>(failure).message)
    }

    @Test
    fun `a cancelled emission claims no further unit`() {

        val plan = plan()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val backend = FakeBackend(pausing = plan.classes.units.first().batches.first, started = started, release = release)

        runBlocking {
            val emission = launch(Dispatchers.Default) {
                CompileSchedule(SerialTaskExecutor(), SilentShapeLedger(), backend).emit(plan, FakeTrapSiteResolver())
            }
            runInterruptible(Dispatchers.IO) { started.await() }
            emission.cancel()
            release.countDown()
            emission.join()

            assertTrue(emission.isCancelled)
        }

        assertTrue(backend.written.size < plan.classes.units.size, "written ${backend.written.size} of ${plan.classes.units.size}")
    }

    @Test
    fun `two modules emitting at once on one executor each receive their own units`() {

        val other = decode(manyFunctions(OTHER_FUNCTIONS))
        val firstPlan = plan()
        val secondPlan = plan(other)
        val (first, second) = runBlocking(Dispatchers.Default) {
            val first = async { CompileSchedule(compileExecutor, SilentShapeLedger(), FakeBackend()).emit(firstPlan, FakeTrapSiteResolver()) }
            val second = async { CompileSchedule(compileExecutor, SilentShapeLedger(), FakeBackend()).emit(secondPlan, FakeTrapSiteResolver()) }
            first.await().getOrThrow { failure -> IllegalStateException(failure.toString()) } to
                second.await().getOrThrow { failure -> IllegalStateException(failure.toString()) }
        }

        assertEquals(firstPlan.classes.units.map(CodeUnit::batches), first.units.map { unit -> unit.unit.batches })
        assertEquals(secondPlan.classes.units.map(CodeUnit::batches), second.units.map { unit -> unit.unit.batches })
        assertEquals(FUNCTIONS, (0 until FUNCTIONS).count { function -> first.outcome(function) is FunctionOutcome.Emitted })
        assertEquals(OTHER_FUNCTIONS, (0 until OTHER_FUNCTIONS).count { function -> second.outcome(function) is FunctionOutcome.Emitted })
    }

    @Test
    fun `every function the frontend cannot compile is listed`() {

        val simd = setOf(1, 3, 4)
        val failing = decode(manyFunctions(SIMD_FUNCTIONS, simd))
        val failure = prepare(failing, TypeEmitter()).getError()

        val frontend = assertIs<CompileFailure.Frontend>(failure)
        assertEquals(simd, frontend.functions.keys)
        assertTrue(frontend.functions.values.all { error -> error == CompilationError.UnsupportedSimd })
    }

    @Test
    fun `the type classes are the same whether their task finishes before or after the frontend`() {

        val large = decode(longFunctions(LONG_FUNCTIONS, LONG_STEPS))
        val late = CountDownLatch(1)
        val timer = Thread {
            Thread.sleep(LATE_MILLIS)
            late.countDown()
        }.apply(Thread::start)

        val early = prepare(large, TypeEmitter()).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val delayed = prepare(large, TypeEmitter(gate = late)).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        timer.join()

        assertEquals(early.typeClasses.generated, delayed.typeClasses.generated)
        assertEquals(early.code.functions, delayed.code.functions)
        assertEquals(early.types.declarations, delayed.types.declarations)
    }

    @Test
    fun `a failing type class task and a failing frontend batch report the frontend functions`() {

        val simd = setOf(0, 2)
        val failing = decode(manyFunctions(SIMD_FUNCTIONS, simd))

        val failure = prepare(failing, TypeEmitter(failure = EmissionFailure.TooLarge("type classes"))).getError()

        assertEquals(simd, assertIs<CompileFailure.Frontend>(failure).functions.keys)
    }

    @Test
    fun `a type class too large for a file is the output too large failure of the compile`() {

        val failure = prepare(module, TypeEmitter(failure = EmissionFailure.TooLarge("type classes"))).getError()

        assertEquals("type classes", assertIs<CompileFailure.OutputTooLarge>(failure).message)
    }

    private fun prepare(
        prepared: Module,
        emitter: ModuleEmitter<Nothing>,
    ): Result<PreparedModule<Nothing>, CompileFailure> {
        return runBlocking {
            ModulePreparation(ThreadTaskExecutor(), TypePlanner(STORAGE_FAMILY, ArtifactTarget.HOTSPOT), emitter).prepare(
                source = SourceModule(prepared, SourceLocations.Unrecorded) { "" },
                spaces = ModuleIndexSpaces(prepared),
                referenceTests = ReferenceTests(prepared.definedTypes),
                declarations = ModuleDeclarationsFactory(prepared),
                policy = POLICY,
            )
        }
    }

    private class TypeEmitter(
        private val gate: CountDownLatch = CountDownLatch(0),
        private val failure: EmissionFailure? = null,
    ) : ModuleEmitter<Nothing> {

        override fun typeClasses(
            module: Module,
            types: TypePlan,
        ): Result<StagedCode<Nothing>, EmissionFailure> {
            gate.await()
            if (failure != null) {
                return Err(failure)
            }
            val generated = listOf("functions ${types.spaces.functionCount}", "types ${types.declarations.definedTypes.size}")
            return Ok(StagedCode(generated, emptyList(), emptyList(), emptyList(), emptyList()))
        }

        override fun signatures(plan: ModulePlan): Result<StagedCode<Nothing>, EmissionFailure> {
            error("the frontend never builds signatures")
        }

        override fun entries(
            plan: ModulePlan,
            groups: List<EntryGroup>,
        ): Result<StagedCode<Nothing>, EmissionFailure> {
            error("the frontend never builds entries")
        }

        override suspend fun seal(
            plan: ModulePlan,
            typeClasses: StagedCode<Nothing>,
            outcomes: FunctionOutcomes<Nothing>,
            source: SourceFacts,
            executor: ParallelTaskExecutor,
        ): Result<SealedModule, EmissionFailure> {
            error("the schedule never seals")
        }
    }

    private fun plan(planned: Module = module): ModulePlan {

        val plannedSpaces = ModuleIndexSpaces(planned)
        val plannedReferenceTests = ReferenceTests(planned.definedTypes)
        val code = ModuleCompiler(planned).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val summaries = code.functions.map(FunctionSummarizer(plannedSpaces, plannedReferenceTests)::summarize)
        val types = TypePlanner(STORAGE_FAMILY, ArtifactTarget.HOTSPOT)
            .plan(planned, ModuleDeclarationsFactory(planned), plannedSpaces, plannedReferenceTests)
        val names = GeneratedClassNames("chasm/schedule/WasmModule")

        return LinkPlanner(
            signatures = SignaturePlanner(names, OBJECT_TYPE),
            entries = EntryPlanner(EntryLimits(EntryGrouping.Shape, 0, ENTRY_GROUP, false), OBJECT_TYPE),
            classes = ClassPlanner(
                names = names,
                batchInstructions = 1,
                batchFunctions = 1,
                chunkGroupInstructions = Int.MAX_VALUE,
                helpedGroups = true,
                parallelism = UNIT_PARALLELISM,
                processors = PROCESSORS,
                methods = FunctionMethods { owner, function, _ -> MethodRef(owner, "f$function", emptyList(), "V") },
                partition = FilePartition { work -> work.indices.map { batch -> batch..batch } },
            ),
            binding = BINDING,
        ).link(types, code, summaries)
    }

    private class FakeTrapSiteResolver : TrapSiteResolver {

        override fun resolve(
            definedFunction: Int,
            isSplit: Boolean,
            methods: List<MethodSites>,
        ): FunctionTrapSites {
            return FunctionTrapSites.EMPTY
        }
    }

    private class FakeBackend(
        private val failing: Set<Int> = emptySet(),
        private val rejecting: Set<Int> = emptySet(),
        private val large: Set<Int> = emptySet(),
        private val pausing: Int = NO_BATCH,
        private val started: CountDownLatch = CountDownLatch(0),
        private val release: CountDownLatch = CountDownLatch(0),
        largeEntry: Int = NO_GROUP,
        largeSignatures: Boolean = false,
    ) : TargetBackend<Nothing> {

        val written: MutableList<Int> = Collections.synchronizedList(ArrayList())

        val threads: MutableSet<Thread> = Collections.synchronizedSet(HashSet())

        override val profile = PROFILE

        override val parallelism = ParallelismPolicy(minimumWork = 0, workPerWorker = 1)

        override val moduleEmitter: ModuleTaskEmitter = ModuleTaskEmitter(largeEntry, largeSignatures)

        override fun unitWriters(
            plan: ModulePlan,
            signatures: StagedCode<Nothing>,
            helpers: ChunkHelpers<Nothing>,
            ledger: ShapeLedger,
        ): UnitWriters<Nothing> {
            return FakeWriters(plan, this)
        }

        fun write(
            plan: ModulePlan,
            unit: CodeUnit,
        ): UnitResult<Nothing> {

            val batch = unit.batches.first
            written += batch
            threads += Thread.currentThread()
            if (batch == pausing) {
                started.countDown()
                release.await()
            }
            Thread.sleep(UNIT_MILLIS)
            check(batch !in failing) { "unit $batch" }
            if (batch in large) {
                return UnitResult.TooLarge(unit, "too large $batch")
            }
            val functions = unit.batches.flatMap { index -> plan.classes.batches[index] }.map { function ->
                if (batch in rejecting) FunctionOutcome.Rejected("rejected") else FunctionOutcome.Emitted(emptyList(), emptyList(), emptyList(), emptyList())
            }

            return UnitResult.Written(UnitOutcomes(unit, functions, EmissionFacts(plan.binding.fieldCount), StagedCode(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())))
        }
    }

    private class FakeWriters(
        private val plan: ModulePlan,
        private val backend: FakeBackend,
    ) : UnitWriters<Nothing> {

        override fun create(): UnitWriter<Nothing> {
            return FakeWriter(plan, backend)
        }
    }

    private class FakeWriter(
        private val plan: ModulePlan,
        private val backend: FakeBackend,
    ) : UnitWriter<Nothing> {

        override val chunkGroups: ChunkGroupBuilder<Nothing>? = null

        override fun write(unit: CodeUnit): UnitResult<Nothing> {
            return backend.write(plan, unit)
        }
    }

    private class ModuleTaskEmitter(
        private val largeEntry: Int,
        private val largeSignatures: Boolean,
    ) : ModuleEmitter<Nothing> {

        val entries: MutableList<Int> = Collections.synchronizedList(ArrayList())

        override fun typeClasses(
            module: Module,
            types: TypePlan,
        ): Result<StagedCode<Nothing>, EmissionFailure> {
            error("emission never builds type classes")
        }

        override fun signatures(plan: ModulePlan): Result<StagedCode<Nothing>, EmissionFailure> {
            if (largeSignatures) {
                return Err(EmissionFailure.TooLarge("signatures"))
            }
            return Ok(StagedCode(listOf("signatures"), emptyList(), emptyList(), emptyList(), emptyList()))
        }

        override fun entries(
            plan: ModulePlan,
            groups: List<EntryGroup>,
        ): Result<StagedCode<Nothing>, EmissionFailure> {
            groups.forEach { group -> entries += group.number }
            val large = groups.firstOrNull { group -> group.number == largeEntry }
            if (large != null) {
                return Err(EmissionFailure.TooLarge("entry ${large.number}"))
            }
            return Ok(StagedCode(groups.map { group -> "entry ${group.number}" }, emptyList(), emptyList(), emptyList(), emptyList()))
        }

        override suspend fun seal(
            plan: ModulePlan,
            typeClasses: StagedCode<Nothing>,
            outcomes: FunctionOutcomes<Nothing>,
            source: SourceFacts,
            executor: ParallelTaskExecutor,
        ): Result<SealedModule, EmissionFailure> {
            error("the schedule never seals")
        }
    }

    private class SerialTaskExecutor : ParallelTaskExecutor {

        override val parallelism: Int = availableParallelProcessors()

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {
            val context = currentCoroutineContext()
            return tasks.map { task -> task(ParallelTaskScope { context.ensureActive() }) }
        }
    }

    private class ThreadTaskExecutor : ParallelTaskExecutor {

        override val parallelism: Int = availableParallelProcessors()

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {

            val results = arrayOfNulls<Any?>(tasks.size)
            val failures = arrayOfNulls<Throwable>(tasks.size)
            val threads = tasks.mapIndexed { index, task ->
                Thread {
                    try {
                        results[index] = task(ParallelTaskScope {})
                    } catch (failure: Throwable) {
                        failures[index] = failure
                    }
                }.apply(Thread::start)
            }
            threads.forEach(Thread::join)
            failures.firstOrNull { failure -> failure != null }?.let { failure -> throw failure }

            @Suppress("UNCHECKED_CAST")
            return results.asList() as List<T>
        }
    }

    private fun decode(bytes: ByteArray): Module {

        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        return WasmModuleValidator(config, decoded).getOrThrow { failure -> IllegalStateException(failure.toString()) }
    }

    private fun manyFunctions(
        count: Int,
        simd: Set<Int> = emptySet(),
    ): ByteArray {

        val body = listOf<Byte>(0x07, 0x00, 0x20, 0x00, 0x41, 0x01, 0x6a, 0x0b)
        val simdBody = listOf<Byte>(0x17, 0x00, 0xfd.toByte(), 0x0c) + List(16) { 0x00.toByte() } + listOf<Byte>(0x1a, 0x20, 0x00, 0x0b)
        val module = ArrayList<Byte>()
        module += listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00)
        module += section(1, listOf(0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f).map(Int::toByte))
        module += section(3, listOf(count.toByte()) + List(count) { 0x00.toByte() })
        module += section(10, listOf(count.toByte()) + List(count) { function -> if (function in simd) simdBody else body }.flatten())

        return module.toByteArray()
    }

    private fun section(
        id: Int,
        content: List<Byte>,
    ): List<Byte> {
        return listOf(id.toByte(), content.size.toByte()) + content
    }

    private fun longFunctions(
        count: Int,
        steps: Int,
    ): ByteArray {

        val body = ArrayList<Byte>()
        body += listOf<Byte>(0x00, 0x20, 0x00)
        repeat(steps) { step -> body += listOf(0x41, (step % 64 + 1).toByte(), 0x6a) }
        body += 0x0b
        val code = leb(count) + List(count) { leb(body.size) + body }.flatten()

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                longSection(1, listOf(0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f).map(Int::toByte)) +
                longSection(3, leb(count) + List(count) { 0x00.toByte() }) +
                longSection(10, code)
        ).toByteArray()
    }

    private fun longSection(
        id: Int,
        content: List<Byte>,
    ): List<Byte> {
        return listOf(id.toByte()) + leb(content.size) + content
    }

    private fun leb(value: Int): List<Byte> {

        val bytes = ArrayList<Byte>()
        var remaining = value
        do {
            var byte = remaining and LOW_SEVEN_BITS
            remaining = remaining ushr 7
            if (remaining != 0) byte = byte or CONTINUATION
            bytes += byte.toByte()
        } while (remaining != 0)

        return bytes
    }

    private companion object {
        const val FUNCTIONS = 12
        const val OTHER_FUNCTIONS = 7
        const val SIMD_FUNCTIONS = 6
        const val PROCESSORS = 8
        const val LONG_FUNCTIONS = 60
        const val LONG_STEPS = 400
        const val LATE_MILLIS = 300L
        const val LOW_SEVEN_BITS = 0x7F
        const val CONTINUATION = 0x80
        const val NO_BATCH = -1
        const val NO_GROUP = -1
        const val ENTRY_GROUP = 64
        const val UNIT_MILLIS = 20L
        val POLICY = FrontendPolicy(devirtualiseIndirectCalls = false, recordProvenance = false)
        val UNIT_PARALLELISM = ParallelismPolicy(minimumWork = 0, workPerWorker = 1)
        val BINDING = BindingLimits(fieldsPerClass = 8_000, fieldsPerMethod = 200)
        val PROFILE = TargetProfile(
            target = ArtifactTarget.HOTSPOT,
            referenceDescriptor = OBJECT_TYPE,
            storage = STORAGE_FAMILY,
            limits = MethodLimits(
                method = 8_000,
                chunk = 8_000,
                chunkOverhead = 0,
                chunkInstructions = 2_000,
                chunkGroupInstructions = 8_000,
                chunkTableExits = 64,
                dispatcher = 8_000,
                homes = 65_535,
                frame = 65_535,
                guard = Int.MAX_VALUE,
            ),
            batches = BatchLimits(instructions = 1, functions = 1),
            files = null,
            binding = BINDING,
            entries = EntryLimits(EntryGrouping.Shape, 0, ENTRY_GROUP, false),
            memory = MemoryMode.Helper,
            elidesDeadRefresh = false,
        )
    }
}
