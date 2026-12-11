package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiled.format.TrapSitesEncoder
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiler.backend.abi.EntryShape
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.ModuleResourceWriter
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionName
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.DexUnitSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.runtime.compiled.CHUNK_CLASS_PREFIX
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClassBackendTest {

    private val module = decodeNamedModule(fixture("scalar"))
    private val code = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }

    @Test
    fun `every function is attempted before the unsupported ones are reported together`() {
        val attempted = ArrayList<Int>()

        val failure = assertIs<CompileFailure.Functions>(
            lower { _, _, _, _, function, _ ->
                synchronized(attempted) { attempted += function.index.index }
                FunctionResult.Rejected("unsupported ${function.index.index}")
            },
        )

        val indices = code.functions.map { function -> function.index.index }
        assertEquals(indices, attempted.sorted())
        assertEquals(indices.associateWith { index -> "unsupported $index" }, failure.reasons)
    }

    @Test
    fun `every signature class is written once`() {

        val typed = decodeNamedModule(fixture("typed_indirect"))
        val typedCode = ModuleCompiler(typed).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val signatures = lowerModule(typed, typedCode).classFiles.map { generated -> generated.internalName }.filter { name -> name.contains("\$Sig") }

        assertTrue(signatures.isNotEmpty())
        assertEquals(signatures.distinct(), signatures)
    }

    @Test
    fun `a class that fills up in the middle of a method is reported too large`() {
        val failure = assertIs<CompileFailure.OutputTooLarge>(
            lower { _, worker, klass, _, _, method ->
                val code = klass.beginStaticMethod(worker.symbols.method(method), maxCodeBytes = Int.MAX_VALUE)
                repeat(Int.MAX_VALUE) { constant ->
                    code.const("constant$constant")
                    code.instruction(Instruction.Pop)
                }
                error("the constant pool never filled")
            },
        )

        assertTrue(Regex("generated class .*\\\$Code0 does not fit in one JVM class: More than 65534 constants in one class").matches(failure.message), failure.message)
    }

    @Test
    fun `a whole method with more constants than one class holds splits into chunk classes`() {

        val module = decodeNamedModule(distinctConstantsModule(OVERFLOWING_CONSTANTS))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

        val generated = lowerModule(module, code, JvmOptions()).generated()

        assertTrue(generated.classes.keys.count { name -> CHUNK_CLASS in name } > 1)
        GeneratedClassLoader(generated).verifyEveryClass()
    }

    @Test
    fun `lowering on several threads writes what lowering on one does`() {
        listOf("huge", "control", "scalar").forEach { name ->
            val module = decodeNamedModule(fixture(name))
            val code = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }

            val options = JvmOptions(splitInstructions = 64)
            val serial = lowerModule(module, code, options).generated().classes.mapValues { (_, bytes) -> bytes.toList() }
            val parallel = lowerModule(module, code, options, ThreadTaskExecutor(), WorkerBackend(ClassBackend(options))).generated().classes.mapValues { (_, bytes) -> bytes.toList() }

            assertEquals(serial, parallel, name)
        }
    }

    @Test
    fun `two compiles with parallel helpers give identical classes`() {

        val module = decodeNamedModule(longFunctionModule(DETACHED_STEPS))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val options = JvmOptions(splitInstructions = DETACHED_SPLIT)

        val compiles = List(2) {
            lowerModule(module, code, options, ThreadTaskExecutor(), WorkerBackend(ClassBackend(options))).generated().classes.mapValues { (_, bytes) -> bytes.toList() }
        }

        assertTrue(compiles.first().keys.count { name -> CHUNK_CLASS in name } > 1)
        assertEquals(compiles[0], compiles[1])
    }

    @Test
    fun `a whole method that fills the batch pool but splits into detached chunks compiles`() {

        val module = decodeNamedModule(distinctConstantsModule(DISTINCT_CONSTANTS))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val options = JvmOptions()
        val shaping = ShapingFunctionLowerer()
        val filling = FunctionLowerer { context, worker, klass, planner, function, method ->
            fillPool(worker, klass, method.owner)
            shaping.lower(context, worker, klass, planner, function, method)
        }

        val generated = lowerResult(module, code, options, backend = LoweringBackend(ClassBackend(options), filling))
            .getOrThrow { failure -> LoweringFailed(failure) }
            .generated()

        assertTrue(generated.classes.keys.count { name -> CHUNK_CLASS in name } > 1)
        GeneratedClassLoader(generated).verifyEveryClass()
    }

    @Test
    fun `detached groups with equally named constants keep their own values after a recut`() {

        val module = decodeNamedModule(separatedJumpTablesModule(LARGE_TABLE_CASES, DETACHED_STEPS))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val options = JvmOptions(splitInstructions = DETACHED_SPLIT, overflowingChunks = setOf(0))

        val generated = lowerModule(module, code, options).generated()
        val loader = GeneratedClassLoader(generated)
        val groups = generated.classes.keys.filter { name -> CHUNK_CLASS in name }.sortedBy { name -> name.substringAfterLast('$').toInt() }
        val first = longs(loader, groups.first())
        val last = longs(loader, groups.last())

        assertTrue(groups.size > 1)
        assertTrue(!first.contentEquals(last))
        assertTrue(first.maxOf { entry -> entry ushr TARGET_SHIFT } < last.minOf { entry -> entry ushr TARGET_SHIFT })
    }

    @Test
    fun `an Android module's function methods stay within the estimated unit limit`() {

        val fixtures = listOf("huge" to fixture("huge"), "long function" to longFunctionModule(LARGE_STEPS))

        fixtures.forEach { (name, bytes) ->

            val generated = generate(bytes, JvmOptions(sizeCounter = DexUnitSizeCounter(), memory = MemoryLowering.UNSAFE))

            val methods = generated.classes.values.flatMap(::measuredMethods).filter { method -> FUNCTION_METHOD.matches(method.node.name) }

            assertTrue(methods.any { method -> CHUNK_METHOD.matches(method.node.name) }, "$name was not split")
            methods.forEach { method ->
                assertTrue(method.dexUnits <= 5_150, "$name ${method.node.name}")
                assertTrue(method.codeLength <= 32_767, "$name ${method.node.name}")
            }
        }
    }

    @Test
    fun `every join of mixed slot kinds lowers whole and under forced cuts`() {

        listOf(null, 1, 3).forEach { split ->
            val generated = generate(fixture("slot_kind_joins"), JvmOptions(splitInstructions = split))
            GeneratedClassLoader(generated).verifyEveryClass()
        }
    }

    @Test
    fun `a JVM module is lowered as before`() {

        val fixtures = listOf("huge", "control", "scalar").map(::fixture) + longFunctionModule(LARGE_STEPS)

        fixtures.forEach { bytes ->

            val default = generate(bytes, JvmOptions())
            val hotspot = generate(bytes, JvmOptions(sizeCounter = BytecodeSizeCounter(8_000)))

            assertEquals(default.classes.keys.toList(), hotspot.classes.keys.toList())
            default.classes.forEach { (name, classBytes) -> assertContentEquals(classBytes, hotspot.classes.getValue(name), name) }
            default.classes.values.flatMap(::measuredMethods).filter { method -> FUNCTION_METHOD.matches(method.node.name) }.forEach { method ->
                assertTrue(method.codeLength <= 8_000, method.node.name)
            }
        }
    }

    @Test
    fun `lowering is deterministic under the unit estimate`() {
        listOf(fixture("huge"), longFunctionModule(LARGE_STEPS)).forEach { bytes ->

            val first = generate(bytes, JvmOptions(sizeCounter = DexUnitSizeCounter()))
            val second = generate(bytes, JvmOptions(sizeCounter = DexUnitSizeCounter()))

            assertEquals(first.classes.keys.toList(), second.classes.keys.toList())
            first.classes.forEach { (name, classBytes) -> assertContentEquals(classBytes, second.classes.getValue(name), name) }
        }
    }

    @Test
    fun `an Android function whose dispatcher passes the unit limit is refused`() {

        val failure = assertFailsWith<LoweringFailed> { forcedSplit(ANDROID_REFUSED_STEPS, DexUnitSizeCounter()) }

        val reason = assertIs<CompileFailure.Functions>(failure.failure).reasons.getValue(0)
        assertTrue(Regex("function needs \\d+ chunks, more than one dispatcher of 5150 estimated DEX code units holds").matches(reason), reason)
    }

    @Test
    fun `a JVM function whose dispatcher passes the short-branch limit is refused`() {

        val failure = assertFailsWith<LoweringFailed> { forcedSplit(JVM_REFUSED_STEPS, BytecodeSizeCounter()) }

        val reason = assertIs<CompileFailure.Functions>(failure.failure).reasons.getValue(0)
        assertTrue(Regex("function needs \\d+ chunks, more than one dispatcher of 32767 bytes holds").matches(reason), reason)
    }

    @Test
    fun `a dispatcher just under the limit is generated`() {

        val android = longestDispatcher(DexUnitSizeCounter(), ANDROID_REFUSED_STEPS)
        val jvm = longestDispatcher(BytecodeSizeCounter(), JVM_REFUSED_STEPS)

        assertTrue(android.dexUnits <= 5_150)
        assertTrue(jvm.codeLength in 8_001..32_767, "${jvm.codeLength} bytes")
    }

    @Test
    fun `each entry class holds one entry group of the module plan`() {

        listOf("managed_lowering", "call_effects", "scalar", "control").forEach { name ->
            val bytes = fixture(name)
            val module = decodeNamedModule(bytes)
            val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
            val entries = classModuleContext(module, code, ModuleDeclarationsFactory(module), JvmOptions(), availableParallelProcessors()).plan.entries

            assertEquals(entries.groups.map { group -> group.members.map(::functionName) }, entryMembers(bytes), name)
        }
    }

    @Test
    fun `a function type declared twice shares one entry class`() {

        val shapes = entryShapes(fixture("repeated_function_types"))

        assertEquals(1, shapes.size)
    }

    @Test
    fun `a module whose function types reach deeply nested types is lowered promptly`() {

        val shapes = CompletableFuture.supplyAsync { entryShapes(fixture("deep_types")) }.get(60, TimeUnit.SECONDS)

        assertEquals(1, shapes.size)
    }

    @Test
    fun `functions returning a number and a reference in different orders have separate entries`() {

        val referenceResults = entryShapes(fixture("result_lanes")).map(EntryShape::referenceResults)

        assertTrue(listOf(false, true) in referenceResults)
        assertTrue(listOf(true, false) in referenceResults)
    }

    private fun longestDispatcher(
        sizeCounter: SizeCounter,
        refusedSteps: Int,
    ): MeasuredMethod {

        var lowered = 1
        var refused = refusedSteps
        while (refused - lowered > 1) {
            val middle = (lowered + refused) / 2
            val fits = runCatching { forcedSplit(middle, sizeCounter) }.exceptionOrNull() !is LoweringFailed
            if (fits) {
                lowered = middle
            } else {
                refused = middle
            }
        }

        assertFailsWith<LoweringFailed> { forcedSplit(lowered + 1, sizeCounter) }
        return forcedSplit(lowered, sizeCounter).classes.values.flatMap(::measuredMethods).single { method -> method.node.name == "f0" }
    }

    private fun fillPool(
        worker: ClassWorkerState,
        klass: ClassBuilder,
        owner: String,
    ) {
        repeat(FILLER_METHODS) { filler ->
            val code = klass.beginStaticMethod(worker.symbols.method(MethodRef(owner, "filler$filler", emptyList(), "V")), maxCodeBytes = Int.MAX_VALUE)
            repeat(FILLER_CONSTANTS) { constant ->
                code.const("filler $filler $constant")
                code.instruction(Instruction.Pop)
            }
            code.returnVoid()
            code.finish()
        }
    }

    private fun longs(
        loader: GeneratedClassLoader,
        name: String,
    ): LongArray {
        val field = loader.loadClass(name.replace('/', '.')).getDeclaredField("f0\$longs0")
        field.isAccessible = true
        return field.get(null) as LongArray
    }

    private fun forcedSplit(
        steps: Int,
        sizeCounter: SizeCounter,
    ): Generated {
        return generate(longFunctionModule(steps), JvmOptions(sizeCounter = sizeCounter, splitInstructions = 1))
    }

    private fun generate(
        bytes: ByteArray,
        options: JvmOptions,
    ): Generated {

        val module = decodeNamedModule(bytes)
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

        return lowerModule(module, code, options).generated()
    }

    private fun entryShapes(bytes: ByteArray): List<EntryShape> {
        return entryClasses(bytes).map { (shape, _) -> shape }
    }

    private fun entryMembers(bytes: ByteArray): List<List<String>> {
        return entryClasses(bytes).map { (_, members) -> members }
    }

    private fun entryClasses(bytes: ByteArray): List<Pair<EntryShape, List<String>>> {

        val module = decodeNamedModule(bytes)
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val shapes = ArrayList<Pair<EntryShape, List<String>>>()

        val options = JvmOptions()
        val classBackend = ClassBackend(options)
        val backend = EmitterBackend(
            backend = classBackend,
            moduleEmitter = ClassModuleEmitter(
                backend = classBackend,
                signatureLowerer = SignatureClassLowerer(),
                entryLowerer = RecordingEntryLowerer(shapes),
                constantsLowerer = ConstantsClassLowerer(),
                bindingLowerer = BindingClassLowerer(),
                moduleClassLowerer = ModuleClassFileLowerer(),
                structsLowerer = ModuleStructMethodsLowerer(),
                structGroupsLowerer = StructGroupClassesLowerer(),
                moduleResources = ModuleResourceWriter(ModuleTableWriter()),
                trapSitesStamper = TrapSitesStamper(),
                trapSitesEncoder = TrapSitesEncoder(),
            ),
        )
        lowerModule(module, code, options, backend = backend)

        return shapes
    }

    private fun lower(functionLowerer: FunctionLowerer): CompileFailure? {
        return lowerResult(module, code, JvmOptions(), backend = LoweringBackend(ClassBackend(JvmOptions()), functionLowerer)).getError()
    }

    private class EmitterBackend(
        backend: ClassBackend,
        override val moduleEmitter: ModuleEmitter<Nothing>,
    ) : TargetBackend<Nothing> by backend

    private class WorkerBackend(
        backend: ClassBackend,
    ) : TargetBackend<Nothing> by backend {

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
        const val LARGE_STEPS = 20_000
        const val ANDROID_REFUSED_STEPS = 2_000
        const val JVM_REFUSED_STEPS = 4_000
        const val DETACHED_STEPS = 12_000
        const val DETACHED_SPLIT = 2_000
        const val DISTINCT_CONSTANTS = 12_000
        const val OVERFLOWING_CONSTANTS = 70_000
        const val FILLER_METHODS = 5
        const val FILLER_CONSTANTS = 5_600
        const val LARGE_TABLE_CASES = 1_100
        const val TARGET_SHIFT = 32
        const val CHUNK_CLASS = "\$$CHUNK_CLASS_PREFIX"
        val FUNCTION_METHOD = Regex("f\\d+(\\\$c\\d+)?")
        val CHUNK_METHOD = Regex("f\\d+\\\$c\\d+")
    }

    private class RecordingEntryLowerer(
        private val shapes: MutableList<Pair<EntryShape, List<String>>>,
    ) : EntryLowerer {

        private val entries = EntryClassLowerer()

        override fun lower(
            klaas: Klaas,
            symbols: ClassSymbols,
            module: ClassModuleContext,
            entry: String,
            methods: List<MethodRef>,
            shape: EntryShape,
            signature: String?,
        ): ByteArray {
            shapes += shape to methods.map { method -> method.name }
            return entries.lower(klaas, symbols, module, entry, methods, shape, signature)
        }
    }
}
