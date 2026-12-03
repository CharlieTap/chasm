package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiler.backend.abi.EntryShape
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.binaryName
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.Fuel
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.dexter.DexFragment
import java.io.File
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DexBackendTest {

    private val module = decodeModule(fixture("scalar"))
    private val code = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }

    @Test
    fun `every function is attempted before the unsupported ones are reported together`() {

        val attempted = ArrayList<Int>()
        val entries = ArrayList<Int>()
        val options = DexOptions()
        val backend = RecordingBackend(
            backend = DexBackend(options),
            lowerer = FunctionLowerer { _, function, _, _ ->
                attempted += function.index.index
                if (function.index.index % 2 == 0) FunctionOutcome.Rejected("unsupported") else FunctionOutcome.Emitted(emptyList(), IntArray(0), emptyList(), emptyList())
            },
            entries = entries,
        )

        val failure = assertIs<CompileFailure.Functions>(lowerResult(module, code, options, backend = backend).getError())

        val indices = code.functions.map { function -> function.index.index }
        assertEquals(indices, attempted)
        assertEquals(indices, entries.sorted())
        assertEquals(indices.filter { index -> index % 2 == 0 }.associateWith { "unsupported" }, failure.reasons)
    }

    @Test
    fun `fixtures lower to the same dex on one worker and several`() {
        for (name in FIXTURES) {
            assertSameDex(name, decodeModule(fixture(name)))
        }
    }

    @Test
    fun `corpus modules lower to the same dex on one worker and several`() {
        val root = System.getProperty("codegen.determinism")?.let(::File) ?: return
        val modules = root.walkTopDown().filter { file -> file.extension == "wasm" }.sortedBy { file -> file.path }.toList()
        assertTrue(modules.isNotEmpty(), "no corpus modules under $root")
        for (file in modules) {
            val module = runCatching { decodeModule(file.readBytes()) }.getOrNull() ?: continue
            assertSameDex(file.name, module)
        }
    }

    @Test
    fun `the module names every generated class once`() {
        val generated = generate(decodeModule(fixture("calls")))
        val classes = generated.dex
            .flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }
            .map { classDef -> binaryName(classDef.type) }

        assertEquals(classes.sorted(), generated.classes.sorted())
        assertEquals(generated.classes.distinct(), generated.classes)
        assertEquals("chasm.dex.WasmModule", generated.moduleClass)
    }

    @Test
    fun `a large module with two entry shapes of about eight thousand functions is eight files and keeps entries out of code files`() {

        val module = decodeModule(twoShapeModule(narrow = 7_999, wide = 8_001))
        val generated = generate(module, DexOptions())
        val files = generated.dex.map { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes.map { classDef -> binaryName(classDef.type) } }
        val codeFiles = files.filter { classes -> classes.any { name -> name.substringAfterLast('$').startsWith("Code") } }

        assertEquals(DEX_FILE_LIMITS.files, generated.dex.size)
        assertEquals(files.flatten().distinct(), files.flatten())
        assertTrue(codeFiles.flatten().none { name -> name.substringAfterLast('$').startsWith("Entry") || name.substringAfterLast('$').startsWith("Install") })
    }

    @Test
    fun `stack traces add a sites resource and data segments a data resource`() {
        val module = decodeModule(fixture("memory"))
        val code = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }

        val traced = lower(module, code, TRACED)
        val untraced = lower(module, code, DexOptions())

        assertEquals(setOf("chasm/dex/WasmModule.chasmdata", "chasm/dex/WasmModule.sites"), traced.resources.map { resource -> resource.path }.toSet())
        assertEquals(setOf("chasm/dex/WasmModule.chasmdata"), untraced.resources.map { resource -> resource.path }.toSet())
    }

    @Test
    fun `functions returning a number and a reference in different orders have separate entries`() {

        val groups = entryGroups(fixture("result_lanes"))
        val numberFirst = groups.single { group -> NUMBER_THEN_REFERENCE_FUNCTION in group.members }
        val referenceFirst = groups.single { group -> REFERENCE_THEN_NUMBER_FUNCTION in group.members }

        assertEquals(listOf(false, true), numberFirst.shape.referenceResults)
        assertEquals(listOf(true, false), referenceFirst.shape.referenceResults)
    }

    @Test
    fun `a module whose function types reach deeply nested types is lowered promptly`() {

        val groups = CompletableFuture.supplyAsync { entryGroups(fixture("deep_types")) }.get(60, TimeUnit.SECONDS)

        assertEquals(1, groups.size)
    }

    @Test
    fun `functions whose references differ only in heap type share an entry class`() {

        val groups = entryGroups(fixture("reference_heap_types"))

        assertEquals(listOf(listOf(0, 1)), groups.map { group -> group.members })
    }

    @Test
    fun `functions of one entry shape share entry classes`() {

        val entryClassCounts = mapOf("gc" to 5, "storage" to 7)

        entryClassCounts.forEach { (name, entryClasses) ->
            assertEquals(entryClasses, entryGroups(fixture(name)).size, name)
        }
    }

    @Test
    fun `the signature classes come first in the first file and exist once`() {

        val calls = decodeModule(fixture("calls"))
        val callsCode = ModuleCompiler(calls).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val generated = lower(calls, callsCode, DexOptions(byteArrayBaseOffset = BYTE_ARRAY_BASE))

        val files = generated.dex.map { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes.map { classDef -> classDef.type } }
        val signatures = files.flatten().filter { type -> type.contains("\$Sig") }
        val firstCode = files.first().indexOfFirst { type -> type.contains("\$Code") }
        assertTrue(signatures.isNotEmpty())
        assertEquals(signatures.distinct(), signatures)
        assertTrue(files.first().take(firstCode).containsAll(signatures), files.first().toString())
    }

    @Test
    fun `entry and signature classes that overflow a file together are placed at class boundaries on one worker and several`() {

        val module = decodeModule(twoShapeModule(narrow = OVERFLOW_FUNCTIONS, wide = OVERFLOW_FUNCTIONS, steps = OVERFLOW_STEPS))
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val options = DexOptions(dexterLimits = { maxMethodReferences = OVERFLOW_METHOD_REFERENCES })

        val serial = lower(module, code, options)
        val parallel = lower(module, code, options, ThreadTaskExecutor(), HelperRecordingBackend(DexBackend(options), OVERFLOW_WORKERS, Collections.synchronizedList(ArrayList())))

        assertTrue(serial.dex.size > 1, "files: ${serial.dex.size}")
        assertEquals(serial.dex.size, parallel.dex.size)
        serial.dex.indices.forEach { file -> assertContentEquals(serial.dex[file], parallel.dex[file], "file $file") }
    }

    @Test
    fun `signature interfaces that fit only across files are split at interface boundaries on one worker and several`() {

        val module = decodeModule(signatureSpreadModule())
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val options = DexOptions(dexterLimits = { maxMethodReferences = SPREAD_METHOD_REFERENCES })

        val serial = lower(module, code, options, processors = SPREAD_PROCESSORS)
        val parallel = lower(module, code, options, ThreadTaskExecutor(), processors = SPREAD_PROCESSORS)

        val plan = dexModuleContext(module, code, options, ModuleDeclarationsFactory(module), SPREAD_PROCESSORS).plan
        assertTrue(plan.signatures.count > SPREAD_METHOD_REFERENCES, "signatures: ${plan.signatures.count}")
        assertTrue(plan.classes.workers > 1, "workers: ${plan.classes.workers}")
        assertEquals(serial.dex.size, parallel.dex.size)
        serial.dex.indices.forEach { file -> assertContentEquals(serial.dex[file], parallel.dex[file], "file $file") }
    }

    private fun signatureSpreadModule(): ByteArray {

        val types = ArrayList<Byte>()
        types += leb(SPREAD_SIGNATURES + 1)
        val parameterTypes = List(SPREAD_SIGNATURES) { signature -> SPREAD_PARAMETER_SHIFTS.map { shift -> NUMBER_TYPES[(signature shr shift) and 0x3] } }
        parameterTypes.forEach { parameters ->
            types += 0x60
            types += leb(parameters.size)
            types += parameters
            types += 0x00
        }
        types += listOf<Byte>(0x60, 0x00, 0x00)

        val functions = ArrayList<Byte>()
        functions += leb(SPREAD_FUNCTIONS)
        repeat(SPREAD_FUNCTIONS) { functions += leb(SPREAD_SIGNATURES) }

        val bodies = ArrayList<Byte>()
        bodies += leb(SPREAD_FUNCTIONS)
        parameterTypes.chunked(SPREAD_SIGNATURES / SPREAD_FUNCTIONS).forEachIndexed { function, signatures ->
            val body = ArrayList<Byte>()
            body += listOf<Byte>(0x01, 0x01, 0x7f)
            repeat(SPREAD_STEPS) { body += listOf<Byte>(0x20, 0x00, 0x41, 0x01, 0x6a, 0x21, 0x00) }
            signatures.forEachIndexed { index, parameters ->
                parameters.forEach { parameter -> body += constantOf(parameter) }
                body += listOf<Byte>(0x41, 0x00, 0x11)
                body += leb(function * signatures.size + index)
                body += 0x00
            }
            body += 0x0b
            bodies += leb(body.size)
            bodies += body
        }

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                moduleSection(1, types) +
                moduleSection(3, functions) +
                moduleSection(4, listOf(0x01, 0x70, 0x00, 0x01)) +
                moduleSection(10, bodies)
        ).toByteArray()
    }

    private fun constantOf(type: Byte): List<Byte> {
        return when (type) {
            I32 -> listOf(0x41, 0x00)
            I64 -> listOf(0x42, 0x00)
            F32 -> listOf(0x43, 0x00, 0x00, 0x00, 0x00)
            else -> listOf(0x44, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        }
    }

    @Test
    fun `an entry task that cannot fit a file is too large`() {

        val calls = decodeModule(fixture("calls"))
        val callsCode = ModuleCompiler(calls).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val backend = DexBackend(DexOptions(dexterLimits = { maxMethodReferences = 0 }))
        val plan = dexModuleContext(calls, callsCode, DexOptions(), ModuleDeclarationsFactory(calls)).plan

        assertIs<EmissionFailure.TooLarge>(backend.moduleEmitter.entries(plan, plan.entries.groups.take(1)).getError())
    }

    @Test
    fun `signatures that cannot fit an empty file fail the compile as too large`() {

        val calls = decodeModule(fixture("calls"))
        val callsCode = ModuleCompiler(calls).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        assertIs<CompileFailure.OutputTooLarge>(lowerResult(calls, callsCode, DexOptions(dexterLimits = { maxMethodReferences = 0 })).getError())
    }

    @Test
    fun `a split function whose groups several workers build gives the bytes of one worker`() {
        assertHelpedBuildsMatchOneWorker(lateResourceFunction(SPLIT_STEPS))
    }

    @Test
    fun `a split function with self tail calls whose groups several workers build and recut gives the bytes of one worker`() {
        assertHelpedBuildsMatchOneWorker(selfTailCallFunction(SPLIT_STEPS))
    }

    private fun assertHelpedBuildsMatchOneWorker(bytes: ByteArray) {

        val late = decodeModule(bytes)
        val lateCode = ModuleCompiler(late).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        listOf(DexOptions(byteArrayBaseOffset = BYTE_ARRAY_BASE), DexOptions(byteArrayBaseOffset = BYTE_ARRAY_BASE, overflowingChunks = setOf(LATE_CHUNK))).forEach { options ->
            val serial = lower(late, lateCode, options)
            listOf(2, 4, Runtime.getRuntime().availableProcessors()).forEach { workers ->
                val helpedOnce = (1..HELP_ATTEMPTS).any {
                    val helped = Collections.synchronizedList(ArrayList<Int>())
                    val parallel = lower(late, lateCode, options, ThreadTaskExecutor(), HelperRecordingBackend(DexBackend(options), workers, helped))

                    assertEquals(serial.dex.size, parallel.dex.size, "$workers workers")
                    serial.dex.indices.forEach { file -> assertContentEquals(serial.dex[file], parallel.dex[file], "$workers workers file $file") }
                    helped.isNotEmpty()
                }
                if (workers >= HELPED_WORKERS) {
                    assertTrue(helpedOnce, "no group was built by a helper with $workers workers")
                }
            }
        }
    }

    private fun selfTailCallFunction(steps: Int): ByteArray {

        val body = ArrayList<Byte>()
        body += listOf<Byte>(0x00, 0x20, 0x00, 0x45, 0x04, 0x40, 0x20, 0x00, 0x12, 0x00, 0x0b, 0x20, 0x00)
        repeat(steps) { step -> body += listOf(0x41, (step % 64 + 1).toByte(), 0x6a) }
        body += listOf<Byte>(0x23, 0x00, 0x6a, 0x12, 0x00, 0x0b)
        val code = ArrayList<Byte>().apply {
            add(0x01)
            addAll(leb(body.size))
            addAll(body)
        }

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                moduleSection(1, listOf(0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f)) +
                moduleSection(3, listOf(0x01, 0x00)) +
                moduleSection(6, listOf(0x01, 0x7f, 0x01, 0x41, 0x00, 0x0b)) +
                moduleSection(10, code)
        ).toByteArray()
    }

    private fun lateResourceFunction(steps: Int): ByteArray {

        val body = ArrayList<Byte>()
        body += listOf<Byte>(0x00, 0x20, 0x00)
        repeat(steps) { step -> body += listOf(0x41, (step % 64 + 1).toByte(), 0x6a) }
        body += listOf<Byte>(0x23, 0x00, 0x6a, 0x28, 0x02, 0x00, 0x0b)
        val code = ArrayList<Byte>().apply {
            add(0x01)
            addAll(leb(body.size))
            addAll(body)
        }

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                moduleSection(1, listOf(0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f)) +
                moduleSection(3, listOf(0x01, 0x00)) +
                moduleSection(5, listOf(0x01, 0x00, 0x01)) +
                moduleSection(6, listOf(0x01, 0x7f, 0x01, 0x41, 0x00, 0x0b)) +
                moduleSection(10, code)
        ).toByteArray()
    }

    @Test
    fun `a byte array base read only inside chunks is pinned in the module class`() {

        val loads = decodeModule(chainedLoads(LOADS))
        val loadsCode = ModuleCompiler(loads).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val generated = lower(loads, loadsCode, DexOptions(byteArrayBaseOffset = BYTE_ARRAY_BASE, splitInstructions = LOAD_SPLIT))

        val classes = generated.dex.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }.associateBy { classDef -> classDef.type }
        val codeClass = classes.getValue(GeneratedClassNames(ENTRY_PATH).code(0))
        val offset = classes.getValue(GeneratedClassNames(ENTRY_PATH).module()).methods.single { method -> method.name == "byteArrayBaseOffset" }
        assertTrue(codeClass.methods.count() > 1, "chunk methods: ${codeClass.methods.map { method -> method.name }}")
        assertEquals(BYTE_ARRAY_BASE, offset.implementation!!.instructions.filterIsInstance<WideLiteralInstruction>().single().wideLiteral)
    }

    @Test
    fun `a function kept in helper form after an oversized inline attempt pins no byte array base`() {

        val module = decodeModule(fixture("pinned_helper"))
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val generated = lower(module, code, DexOptions(byteArrayBaseOffset = BYTE_ARRAY_BASE))

        val classes = generated.dex.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }.associateBy { classDef -> classDef.type }
        val offset = classes.getValue(GeneratedClassNames(ENTRY_PATH).module()).methods.single { method -> method.name == "byteArrayBaseOffset" }
        val unsafeFields = classes.values.flatMap { classDef -> classDef.fields }.filter { field -> field.type == UNSAFE_TYPE }
        assertEquals(emptyList(), unsafeFields.map { field -> "${field.definingClass}->${field.name}" })
        assertEquals(UNPINNED_OFFSET, offset.implementation!!.instructions.filterIsInstance<WideLiteralInstruction>().single().wideLiteral)
    }

    private fun chainedLoads(loads: Int): ByteArray {

        val body = ArrayList<Byte>()
        body += listOf<Byte>(0x00, 0x20, 0x00)
        repeat(loads) { body += listOf<Byte>(0x28, 0x02, 0x00) }
        body += 0x0b
        val code = ArrayList<Byte>().apply {
            add(0x01)
            addAll(leb(body.size))
            addAll(body)
        }

        return (
            listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
                moduleSection(1, listOf(0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f)) +
                moduleSection(3, listOf(0x01, 0x00)) +
                moduleSection(5, listOf(0x01, 0x00, 0x01)) +
                moduleSection(10, code)
        ).toByteArray()
    }

    private fun moduleSection(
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

    private fun assertSameDex(
        name: String,
        module: Module,
    ) {

        for (options in OPTIONS) {
            val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = false, devirtualiseIndirectCalls = true)
                .getOrThrow { IllegalStateException(it.toString()) }
            val serial = lowerResult(module, code, options)
            val parallel = lowerResult(module, code, options, ThreadTaskExecutor(), WorkerBackend(DexBackend(options)))

            if (serial.isErr || parallel.isErr) {
                assertEquals(serial.getError()?.toString(), parallel.getError()?.toString(), "$name failed differently")
                continue
            }
            val expected = serial.getOrThrow { failure -> IllegalStateException(failure.toString()) }
            val actual = parallel.getOrThrow { failure -> IllegalStateException(failure.toString()) }
            assertEquals(expected.dex.size, actual.dex.size, "$name file count")
            expected.dex.indices.forEach { file -> assertContentEquals(expected.dex[file], actual.dex[file], "$name file $file") }
            assertEquals(expected.moduleClass, actual.moduleClass, "$name module class")
            assertEquals(expected.classes, actual.classes, "$name classes")
            assertEquals(expected.resources.map { resource -> resource.path }, actual.resources.map { resource -> resource.path }, "$name resources")
            expected.resources.zip(actual.resources).forEach { (first, second) -> assertContentEquals(first.bytes, second.bytes, "$name ${first.path}") }
        }
    }

    private fun entryGroups(bytes: ByteArray): List<LoweredEntryGroup> {

        val module = decodeModule(bytes)
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val groups = ArrayList<LoweredEntryGroup>()
        val options = DexOptions()
        val dex = DexBackend(options)
        val backend = EmitterBackend(
            backend = dex,
            moduleEmitter = dex.moduleEmitter(
                entryLowerer = { file, group, entryPath, bindingClass ->
                    groups += LoweredEntryGroup(group.members.map { member -> member.index }, group.shape)
                    EntryClassLowerer().lower(file, group, entryPath, bindingClass)
                },
                installLowerer = InstallEntriesLowerer(),
            ),
        )

        lower(module, code, options, backend = backend)

        return groups
    }

    private data class LoweredEntryGroup(
        val members: List<Int>,
        val shape: EntryShape,
    )

    private class RecordingBackend(
        private val backend: DexBackend,
        private val lowerer: FunctionLowerer,
        private val entries: MutableList<Int>,
    ) : TargetBackend<DexFragment> by backend {

        override val moduleEmitter: ModuleEmitter<DexFragment> = backend.moduleEmitter(
            entryLowerer = { _, group, _, _ ->
                entries += group.members.map { member -> member.index }
                "Entry${group.number}"
            },
            installLowerer = { _, _, _, _ -> emptyList() },
        )

        override fun unitWriters(
            plan: ModulePlan,
            signatures: StagedCode<DexFragment>,
            helpers: ChunkHelpers<DexFragment>,
            ledger: ShapeLedger,
        ): UnitWriters<DexFragment> {
            return FixedLowererWriters(backend.context(plan), lowerer)
        }
    }

    private class EmitterBackend(
        backend: DexBackend,
        override val moduleEmitter: ModuleEmitter<DexFragment>,
    ) : TargetBackend<DexFragment> by backend

    private class HelperRecordingBackend(
        private val backend: DexBackend,
        workers: Int,
        private val helped: MutableList<Int>,
    ) : TargetBackend<DexFragment> by backend {

        override val parallelism = ParallelismPolicy(minimumWork = 0, workPerWorker = 1, maximumWorkers = workers)

        override fun unitWriters(
            plan: ModulePlan,
            signatures: StagedCode<DexFragment>,
            helpers: ChunkHelpers<DexFragment>,
            ledger: ShapeLedger,
        ): UnitWriters<DexFragment> {
            return RecordingWriters(backend.unitWriters(plan, signatures, helpers, ledger), helped)
        }
    }

    private class RecordingWriters(
        private val writers: UnitWriters<DexFragment>,
        private val helped: MutableList<Int>,
    ) : UnitWriters<DexFragment> {

        override fun create(): UnitWriter<DexFragment> {
            return RecordingWriter(writers.create(), helped)
        }
    }

    private class RecordingWriter(
        private val writer: UnitWriter<DexFragment>,
        helped: MutableList<Int>,
    ) : UnitWriter<DexFragment> {

        override val chunkGroups: ChunkGroupBuilder<DexFragment>? = writer.chunkGroups?.let { builder -> RecordingGroups(builder, helped) }

        override fun write(unit: CodeUnit): UnitResult<DexFragment> {
            return writer.write(unit)
        }
    }

    private class RecordingGroups(
        private val builder: ChunkGroupBuilder<DexFragment>,
        private val helped: MutableList<Int>,
    ) : ChunkGroupBuilder<DexFragment> {

        override fun build(
            plan: FunctionPlan,
            chunks: ChunkPlan,
            group: ChunkGroup,
        ): ChunkResult<DexFragment> {
            helped += group.id
            return builder.build(plan, chunks, group)
        }
    }

    private class WorkerBackend(
        backend: DexBackend,
    ) : TargetBackend<DexFragment> by backend {

        override val parallelism = ParallelismPolicy(minimumWork = 0, workPerWorker = 1)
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

    private companion object {
        const val NUMBER_THEN_REFERENCE_FUNCTION = 1
        const val REFERENCE_THEN_NUMBER_FUNCTION = 2
        val FIXTURES = listOf("bench", "bench_gc", "calls", "control", "devirtualisation", "eh", "gc", "memory", "restart", "routes", "routes_eh", "scalar", "slot_kinds", "tail", "wide")
        val OPTIONS = listOf(
            DexOptions(entryClass = "com.example.Guest", byteArrayBaseOffset = 16L),
            DexOptions(
                entryClass = "com.example.Guest",
                runtime = RuntimeConfig(interrupts = true, stacktraces = true, limits = Limits(cpu = CpuLimits.Metered(Fuel(FUEL)))),
                byteArrayBaseOffset = 16L,
                splitInstructions = 40,
            ),
        )
        const val FUEL = 1_000_000L
        const val LOADS = 120
        const val SPLIT_STEPS = 12_000
        const val LATE_CHUNK = 5
        const val HELP_ATTEMPTS = 5
        const val HELPED_WORKERS = 4
        const val LOAD_SPLIT = 20
        const val BYTE_ARRAY_BASE = 16L
        const val UNSAFE_TYPE = "Lsun/misc/Unsafe;"
        const val OVERFLOW_FUNCTIONS = 64
        const val OVERFLOW_STEPS = 80
        const val OVERFLOW_METHOD_REFERENCES = 96
        const val OVERFLOW_WORKERS = 4
        const val SPREAD_SIGNATURES = 64
        const val SPREAD_FUNCTIONS = 8
        const val SPREAD_PROCESSORS = 4
        const val SPREAD_STEPS = 2_500
        const val SPREAD_METHOD_REFERENCES = 48
        const val I32: Byte = 0x7f
        const val I64: Byte = 0x7e
        const val F32: Byte = 0x7d
        val NUMBER_TYPES = listOf(I32, I64, F32, 0x7c.toByte())
        val SPREAD_PARAMETER_SHIFTS = listOf(4, 2, 0)
        const val ENTRY_PATH = "chasm/dex/WasmModule"
        const val LOW_SEVEN_BITS = 0x7F
        const val CONTINUATION = 0x80
    }
}
