package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.ReferenceType
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import com.github.michaelbull.result.getOrThrow
import com.github.michaelbull.result.mapError
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.driver.CompileSchedule
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.driver.TrapSiteSource
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.config.bytes
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.dexter.DexFragment
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.StringWriter

internal fun decodeModule(
    bytes: ByteArray,
): Module {
    val config = ModuleConfig()
    val module = WasmModuleDecoder(config, bytes).getOrThrow { IllegalStateException(it.toString()) }
    return WasmModuleValidator(config, module).getOrThrow { IllegalStateException(it.toString()) }
}

internal fun generate(
    module: Module,
    options: DexOptions = TRACED,
): SealedModule {
    val code = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }
    return lower(module, code, options)
}

internal fun lower(
    module: Module,
    code: CirModule,
    options: DexOptions,
    executor: ParallelTaskExecutor = SerialTaskExecutor(),
    backend: TargetBackend<DexFragment> = DexBackend(options),
    processors: Int = availableParallelProcessors(),
): SealedModule {
    return lowerResult(module, code, options, executor, backend, processors = processors).getOrElse { failure -> throw LoweringFailed(failure) }
}

internal fun lowerResult(
    module: Module,
    code: CirModule,
    options: DexOptions,
    executor: ParallelTaskExecutor = SerialTaskExecutor(),
    backend: TargetBackend<DexFragment> = DexBackend(options),
    locations: SourceLocations = SourceLocations.Unrecorded,
    processors: Int = availableParallelProcessors(),
): Result<SealedModule, CompileFailure> = runBlocking {
    val planning = DexBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = planning.typePlanner().plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
    val plan = planning.linkPlanner(processors, backend.parallelism).link(types, code, summaries)
    val typeClasses = backend.moduleEmitter.typeClasses(module, types).getOrElse { failure ->
        return@runBlocking Err(emissionFailure(failure))
    }
    val trapSites = if (options.stacktraces) TrapSiteSource(module, code, locations, TrapSourceLocator()) else null
    val outcomes = CompileSchedule(executor, SilentShapeLedger(), backend).emit(plan, trapSites).getOrElse { failure ->
        return@runBlocking Err(failure)
    }
    val rejected = outcomes.rejected()
    if (rejected.isNotEmpty()) {
        return@runBlocking Err(CompileFailure.Functions(rejected))
    }
    backend.moduleEmitter.seal(plan, typeClasses, outcomes, SourceFacts(module), executor).mapError(::emissionFailure)
}

private fun emissionFailure(failure: EmissionFailure): CompileFailure {
    return when (failure) {
        is EmissionFailure.TooLarge -> CompileFailure.OutputTooLarge(failure.message)
        is EmissionFailure.Unsupported -> CompileFailure.Unsupported(failure.message)
    }
}

internal class LoweringFailed(
    val failure: CompileFailure,
) : IllegalStateException(
        when (failure) {
            is CompileFailure.Functions -> "cannot generate functions: " + failure.reasons.entries.joinToString { (index, reason) -> "$index ($reason)" }
            is CompileFailure.OutputTooLarge -> failure.message
            is CompileFailure.Unsupported -> failure.message
            else -> failure.toString()
        },
    )

internal class SerialTaskExecutor : ParallelTaskExecutor {

    override val parallelism: Int = availableParallelProcessors()

    override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {
        return tasks.map { task -> task(ParallelTaskScope {}) }
    }
}

internal val SealedModule.dex: List<ByteArray>
    get() = dexFiles

internal fun SealedModule.resource(path: String): ByteArray? {
    return resources.firstOrNull { resource -> resource.path == path }?.bytes
}

internal val TRACED = DexOptions(runtime = RuntimeConfig(stacktraces = true))

internal val TRACED_WITH_HEAP_LIMIT = DexOptions(
    runtime = RuntimeConfig(
        stacktraces = true,
        limits = Limits(memory = MemoryLimits(gcHeap = 16.MB)),
    ),
)

internal val TRACED_WITH_TINY_HEAP_LIMIT = DexOptions(
    runtime = RuntimeConfig(
        stacktraces = true,
        limits = Limits(memory = MemoryLimits(gcHeap = 8.bytes)),
    ),
)

internal fun fixture(
    name: String,
): ByteArray =
    checkNotNull(DexFixtures::class.java.classLoader.getResourceAsStream("fixtures/$name.wasm")) {
        "missing fixture $name"
    }.use { it.readBytes() }

internal fun renderSmali(
    dex: List<ByteArray>,
): String {
    val options = BaksmaliOptions()
    val classes = dex.flatMap { DexBackedDexFile(Opcodes.forApi(MIN_API), it).classes }
    return classes.sortedBy { it.type }.joinToString("\n") { classDef ->
        val writer = StringWriter()
        BaksmaliWriter(writer).use { ClassDefinition(options, classDef).writeTo(it) }
        writer.toString()
    }
}

internal data class RuntimeMember(
    val owner: String,
    val name: String,
    val descriptor: String,
) : Comparable<RuntimeMember> {
    override fun compareTo(
        other: RuntimeMember,
    ): Int = toString().compareTo(other.toString())

    override fun toString(): String = "$owner->$name$descriptor"
}

internal fun runtimeMethods(
    dex: List<ByteArray>,
): Set<RuntimeMember> {
    val files = dex.map { DexBackedDexFile(Opcodes.forApi(MIN_API), it) }
    val generated = files.flatMap { file -> file.classes.map { it.type } }.toSet()
    return files.flatMap { file -> file.getReferences(ReferenceType.METHOD) }
        .map { it as MethodReference }
        .filter { it.definingClass !in generated }
        .map { RuntimeMember(it.definingClass, it.name, "(${it.parameterTypes.joinToString("")})${it.returnType}") }
        .toSortedSet()
}

internal fun runtimeFields(
    dex: List<ByteArray>,
): Set<RuntimeMember> {
    val files = dex.map { DexBackedDexFile(Opcodes.forApi(MIN_API), it) }
    val generated = files.flatMap { file -> file.classes.map { it.type } }.toSet()
    return files.flatMap { file -> file.getReferences(ReferenceType.FIELD) }
        .map { it as FieldReference }
        .filter { it.definingClass !in generated }
        .map { RuntimeMember(it.definingClass, it.name, it.type) }
        .toSortedSet()
}

internal fun zeroOffsetBranches(
    dex: List<ByteArray>,
): List<String> = dex.flatMap { bytes ->
    DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes.flatMap { classDef ->
        classDef.methods.flatMap { method ->
            method.implementation?.instructions?.toList().orEmpty()
                .filter { it is OffsetInstruction && it.codeOffset == 0 && it.opcode != Opcode.GOTO_32 }
                .map { "${classDef.type}->${method.name}: ${it.opcode}" }
        }
    }
}

internal fun assertGolden(
    name: String,
    actual: String,
) {
    val file = File(GOLDEN_DIRECTORY, name)
    if (System.getProperty("codegen.dex.updateGolden") == "true") {
        file.parentFile.mkdirs()
        file.writeText(actual)
    }
    kotlin.test.assertTrue(file.exists(), "no golden $name; run with -Dcodegen.dex.updateGolden=true to write it")
    kotlin.test.assertEquals(file.readText(), actual, "golden $name differs; rerun with -Dcodegen.dex.updateGolden=true after reviewing")
}

private val GOLDEN_DIRECTORY = File(System.getProperty("user.dir"), "src/jvmTest/golden")

internal const val MIN_API = 26

private object DexFixtures

internal class LoweringBackend(
    private val backend: DexBackend,
    private val lowerer: FunctionLowerer,
) : TargetBackend<DexFragment> by backend {

    override fun unitWriters(
        plan: ModulePlan,
        signatures: StagedCode<DexFragment>,
        helpers: ChunkHelpers<DexFragment>,
        ledger: ShapeLedger,
    ): UnitWriters<DexFragment> {
        return FixedLowererWriters(backend.context(plan), lowerer)
    }
}

internal class FixedLowererWriters(
    private val context: DexModuleContext,
    private val lowerer: FunctionLowerer,
) : UnitWriters<DexFragment> {

    override fun create(): UnitWriter<DexFragment> {
        return DexUnitWriter(context, lowerer)
    }
}

internal fun twoShapeModule(
    narrow: Int,
    wide: Int,
    steps: Int = STEPS_PER_FUNCTION,
): ByteArray {

    val types = byteArrayOf(0x02, 0x60, 0x01, 0x7f, 0x01, 0x7f, 0x60, 0x01, 0x7e, 0x01, 0x7e)
    val functions = narrow + wide
    val declarations = ArrayList<Byte>().apply {
        addAll(leb(functions))
        repeat(narrow) { add(0x00) }
        repeat(wide) { add(0x01) }
    }
    val narrowBody = body(addOpcode = 0x6a, constOpcode = 0x41, steps = steps)
    val wideBody = body(addOpcode = 0x7c, constOpcode = 0x42, steps = steps)
    val code = ArrayList<Byte>().apply {
        addAll(leb(functions))
        repeat(narrow) {
            addAll(leb(narrowBody.size))
            addAll(narrowBody)
        }
        repeat(wide) {
            addAll(leb(wideBody.size))
            addAll(wideBody)
        }
    }

    return (
        listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00) +
            section(1, types.asList()) + section(3, declarations) + section(10, code)
    ).toByteArray()
}

private fun body(
    addOpcode: Int,
    constOpcode: Int,
    steps: Int,
): List<Byte> {

    val instructions = ArrayList<Byte>()
    instructions += 0x00
    instructions += 0x20
    instructions += 0x00
    repeat(steps) { step ->
        instructions += constOpcode.toByte()
        instructions += (step % 64 + 1).toByte()
        instructions += addOpcode.toByte()
    }
    instructions += 0x0b

    return instructions
}

private fun section(
    id: Int,
    content: List<Byte>,
): List<Byte> {
    return listOf(id.toByte()) + leb(content.size) + content
}

private fun leb(value: Int): List<Byte> {

    val bytes = ArrayList<Byte>()
    var rest = value
    do {
        val low = rest and 0x7f
        rest = rest ushr 7
        bytes += (if (rest != 0) low or 0x80 else low).toByte()
    } while (rest != 0)

    return bytes
}

private const val STEPS_PER_FUNCTION = 12
