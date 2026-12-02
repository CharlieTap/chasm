package io.github.charlietap.chasm.compiler.backend.jvm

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
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.runBlocking
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import java.io.ByteArrayOutputStream
import java.io.OutputStream

internal fun fixture(
    name: String,
): ByteArray =
    checkNotNull(JvmOptions::class.java.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
        .use { it.readBytes() }

internal fun decodeModule(
    bytes: ByteArray,
    config: ModuleConfig = ModuleConfig(),
): Module {
    val module = WasmModuleDecoder(config, bytes).getOrThrow { IllegalStateException(it.toString()) }
    return WasmModuleValidator(config, module).getOrThrow { IllegalStateException(it.toString()) }
}

internal fun lowerModule(
    module: Module,
    code: CirModule,
    options: JvmOptions = JvmOptions(),
    executor: ParallelTaskExecutor = SerialTaskExecutor(),
    backend: TargetBackend<Nothing> = ClassBackend(options),
    trapSites: Map<Int, FunctionTrapSites> = emptyMap(),
): SealedModule {
    return lowerResult(module, code, options, executor, backend, trapSites).getOrElse { failure -> throw LoweringFailed(failure) }
}

internal fun lowerResult(
    module: Module,
    code: CirModule,
    options: JvmOptions = JvmOptions(),
    executor: ParallelTaskExecutor = SerialTaskExecutor(),
    backend: TargetBackend<Nothing> = ClassBackend(options),
    trapSites: Map<Int, FunctionTrapSites> = emptyMap(),
): Result<SealedModule, CompileFailure> = runBlocking {
    val planning = ClassBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = planning.typePlanner().plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
    val plan = planning.linkPlanner().link(types, code, summaries)
    val typeClasses = backend.moduleEmitter.typeClasses(module, types).getOrElse { failure ->
        return@runBlocking Err(emissionFailure(failure))
    }
    val outcomes = CompileSchedule(executor, SilentShapeLedger(), backend).emit(plan).getOrElse { failure ->
        return@runBlocking Err(failure)
    }
    val rejected = outcomes.rejected()
    if (rejected.isNotEmpty()) {
        return@runBlocking Err(CompileFailure.Functions(rejected))
    }
    backend.moduleEmitter.seal(plan, typeClasses, outcomes, SourceFacts(module, trapSites), executor).mapError(::emissionFailure)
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

    override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {
        return tasks.map { task -> task(ParallelTaskScope {}) }
    }
}

internal fun SealedModule.generated(): Generated {
    return Generated().also { output ->
        classFiles.forEach { generated -> output.classFile(generated.internalName, generated.bytes) }
        resources.forEach { resource -> output.resource(resource.path) { stream -> stream.write(resource.bytes) } }
    }
}

internal fun decodeNamedModule(
    bytes: ByteArray,
): Module =
    runCatching { decodeModule(bytes, ModuleConfig(decodeNameSection = true)) }.getOrElse { decodeModule(bytes) }

internal fun longFunctionModule(steps: Int): ByteArray {

    val body = ArrayList<Byte>()
    body.bytes(0x00, 0x20, 0x00, 0x41, 0x01, 0x20, 0x01, 0x6e, 0x6a, 0x21, 0x00)
    repeat(steps) { step ->
        if (step % 8 == 7) {
            body.bytes(0x20, 0x00, 0x41, 0x00, 0x48, 0x04, 0x40, 0x20, 0x00, 0x41, 0x03, 0x6a, 0x21, 0x00, 0x0b)
        } else {
            body.bytes(0x20, 0x00, 0x41, step % 5 + 1, 0x6a, 0x21, 0x00)
        }
    }
    body.bytes(0x20, 0x00, 0x0b)

    val module = ArrayList<Byte>()
    module.bytes(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00)
    module.section(1, listOf(0x01, 0x60, 0x02, 0x7f, 0x7f, 0x01, 0x7f).map(Int::toByte))
    module.section(3, listOf<Byte>(0x01, 0x00))
    module.section(7, listOf(0x01, 0x03, 'r'.code, 'u'.code, 'n'.code, 0x00, 0x00).map(Int::toByte))
    module.section(
        10,
        ArrayList<Byte>().apply {
            bytes(0x01)
            leb(body.size)
            addAll(body)
        },
    )

    return module.toByteArray()
}

private fun ArrayList<Byte>.bytes(vararg values: Int) {
    values.forEach { value -> add(value.toByte()) }
}

private fun ArrayList<Byte>.leb(value: Int) {

    var rest = value
    do {
        val low = rest and 0x7f
        rest = rest ushr 7
        add((if (rest != 0) low or 0x80 else low).toByte())
    } while (rest != 0)
}

private fun ArrayList<Byte>.section(
    id: Int,
    content: List<Byte>,
) {
    bytes(id)
    leb(content.size)
    addAll(content)
}

internal class MeasuredMethod(
    val node: MethodNode,
    val codeLength: Int,
)

internal fun measuredMethods(bytes: ByteArray): List<MeasuredMethod> {

    val reader = ClassReader(bytes)
    val owner = ClassNode()
    reader.accept(owner, 0)

    return owner.methods.filter { method -> method.instructions.size() > 0 }.map { method ->
        val end = LabelNode()
        method.instructions.add(end)
        val writer = ClassWriter(reader, 0)
        writer.visit(owner.version, owner.access, owner.name, owner.signature, owner.superName, owner.interfaces.toTypedArray())
        method.accept(writer)
        MeasuredMethod(method, end.label.offset)
    }
}

internal class Generated : JvmOutput {
    val classes = LinkedHashMap<String, ByteArray>()
    val resources = LinkedHashMap<String, ByteArray>()

    override fun classFile(
        internalName: String,
        bytes: ByteArray,
    ) {
        check(classes.put(internalName, bytes) == null) { "class $internalName generated twice" }
    }

    override fun <T> resource(
        path: String,
        write: (OutputStream) -> T,
    ): T {
        val stream = ByteArrayOutputStream()
        val result = write(stream)
        check(resources.put(path, stream.toByteArray()) == null) { "resource $path generated twice" }
        return result
    }
}

internal class GeneratedClassLoader(
    private val generated: Generated,
) : ClassLoader(Generated::class.java.classLoader) {

    override fun findClass(name: String): Class<*> {
        val bytes = generated.classes[name.replace('.', '/')] ?: throw ClassNotFoundException(name)
        return defineClass(name, bytes, 0, bytes.size)
    }

    fun verifyEveryClass() {
        generated.classes.keys.forEach { name ->
            Class.forName(name.replace('/', '.'), true, this)
        }
    }
}

internal class LoweringBackend(
    private val backend: ClassBackend,
    private val lowerer: FunctionLowerer,
) : TargetBackend<Nothing> by backend {

    override fun unitWriters(
        plan: ModulePlan,
        signatures: StagedCode<Nothing>,
        helpers: ChunkHelpers<Nothing>,
        ledger: ShapeLedger,
    ): UnitWriters<Nothing> {
        return FixedLowererWriters(backend.context(plan), lowerer)
    }
}

internal class FixedLowererWriters(
    private val context: ClassModuleContext,
    private val lowerer: FunctionLowerer,
) : UnitWriters<Nothing> {

    override fun create(): UnitWriter<Nothing> {
        return ClassUnitWriter(context, lowerer, chunkGroups = null)
    }
}
