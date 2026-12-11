package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import com.github.michaelbull.result.getOrThrow
import com.github.michaelbull.result.mapError
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.FlowLocalAssigner
import io.github.charlietap.chasm.compiler.backend.jvm.lower.FunctionFacts
import io.github.charlietap.chasm.compiler.backend.jvm.lower.LocalKinds
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Locals
import io.github.charlietap.chasm.compiler.backend.jvm.lower.LowerContext
import io.github.charlietap.chasm.compiler.backend.jvm.size.BRANCH_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.DOUBLE_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.DexUnitSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.FIELD_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.FLOAT_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.GOTO_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.INCREMENT_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.NEW_ARRAY_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.STRING_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.TYPE_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.VAR_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.intUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.invokeUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.longUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.lookupSwitchUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.operandlessUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.tableSwitchUnits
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
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import kotlinx.coroutines.runBlocking
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.lang.reflect.Method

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
    locations: SourceLocations = SourceLocations.Unrecorded,
): SealedModule {
    return lowerResult(module, code, options, executor, backend, locations).getOrElse { failure -> throw LoweringFailed(failure) }
}

internal fun lowerResult(
    module: Module,
    code: CirModule,
    options: JvmOptions = JvmOptions(),
    executor: ParallelTaskExecutor = SerialTaskExecutor(),
    backend: TargetBackend<Nothing> = ClassBackend(options),
    locations: SourceLocations = SourceLocations.Unrecorded,
): Result<SealedModule, CompileFailure> = runBlocking {
    val planning = ClassBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = planning.typePlanner().plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
    val plan = planning.linkPlanner(executor.parallelism).link(types, code, summaries)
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

internal fun SealedModule.generated(): Generated {
    return Generated().also { output ->
        classFiles.forEach { generated -> output.classFile(generated.internalName, generated.bytes) }
        resources.forEach { resource -> output.resource(resource.path) { stream -> stream.write(resource.bytes) } }
    }
}

internal fun decodeNamedModule(
    bytes: ByteArray,
): Module =
    runCatching { decodeModule(bytes, ModuleConfig(decodedCustomSections = setOf(CustomSection.Name))) }.getOrElse { decodeModule(bytes) }

internal fun longFunctionModule(steps: Int): ByteArray {
    return functionModule {
        bytes(0x20, 0x00, 0x41, 0x01, 0x20, 0x01, 0x6e, 0x6a, 0x21, 0x00)
        longSteps(steps)
    }
}

internal fun distinctConstantsModule(constants: Int): ByteArray {
    return functionModule {
        repeat(constants) { constant ->
            bytes(0x20, 0x00, 0x41)
            signedLeb(DISTINCT_CONSTANT_BASE + constant)
            bytes(0x6a, 0x21, 0x00)
        }
    }
}

internal fun separatedJumpTablesModule(
    cases: Int,
    stepsBetween: Int,
): ByteArray {
    return functionModule {
        jumpTable(cases)
        longSteps(stepsBetween)
        jumpTable(cases)
    }
}

private fun ArrayList<Byte>.jumpTable(cases: Int) {
    bytes(0x02, 0x40, 0x02, 0x40, 0x20, 0x01, 0x0e)
    leb(cases)
    repeat(cases) { case -> bytes(case % 2) }
    bytes(0x01, 0x0b, 0x20, 0x00, 0x41, 0x07, 0x6a, 0x21, 0x00, 0x0b)
}

private fun ArrayList<Byte>.longSteps(steps: Int) {
    repeat(steps) { step ->
        if (step % 8 == 7) {
            bytes(0x20, 0x00, 0x41, 0x00, 0x48, 0x04, 0x40, 0x20, 0x00, 0x41, 0x03, 0x6a, 0x21, 0x00, 0x0b)
        } else {
            bytes(0x20, 0x00, 0x41, step % 5 + 1, 0x6a, 0x21, 0x00)
        }
    }
}

private fun functionModule(instructions: ArrayList<Byte>.() -> Unit): ByteArray {

    val body = ArrayList<Byte>()
    body.bytes(0x00)
    body.instructions()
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

private fun ArrayList<Byte>.signedLeb(value: Int) {

    var rest = value
    while (true) {
        val low = rest and 0x7f
        rest = rest shr 7
        if ((rest == 0 && low and 0x40 == 0) || (rest == -1 && low and 0x40 != 0)) {
            add(low.toByte())
            return
        }
        add((low or 0x80).toByte())
    }
}

private const val DISTINCT_CONSTANT_BASE = 100_000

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
) {

    val instructionUnits: Int
        get() {
            var units = 0
            node.instructions.forEach { instruction -> units += dexUnitsOf(instruction) }
            return units
        }

    val dexUnits: Int
        get() {
            return DexUnitSizeCounter().total(codeLength, instructionUnits)
        }
}

private fun dexUnitsOf(instruction: AbstractInsnNode): Int {
    return when (instruction.type) {
        AbstractInsnNode.INSN -> operandlessUnits(instruction.opcode)
        AbstractInsnNode.VAR_INSN -> VAR_UNITS
        AbstractInsnNode.INT_INSN -> if (instruction.opcode == Opcodes.NEWARRAY) NEW_ARRAY_UNITS else intUnits((instruction as IntInsnNode).operand)
        AbstractInsnNode.LDC_INSN -> when (val constant = (instruction as LdcInsnNode).cst) {
            is Int -> intUnits(constant)
            is Long -> longUnits(constant)
            is Float -> FLOAT_UNITS
            is Double -> DOUBLE_UNITS
            else -> STRING_UNITS
        }
        AbstractInsnNode.METHOD_INSN -> invokeUnits(Type.getReturnType((instruction as MethodInsnNode).desc).descriptor)
        AbstractInsnNode.JUMP_INSN -> if (instruction.opcode == Opcodes.GOTO) GOTO_UNITS else BRANCH_UNITS
        AbstractInsnNode.FIELD_INSN -> FIELD_UNITS
        AbstractInsnNode.TYPE_INSN -> TYPE_UNITS
        AbstractInsnNode.IINC_INSN -> INCREMENT_UNITS
        AbstractInsnNode.TABLESWITCH_INSN -> tableSwitchUnits((instruction as TableSwitchInsnNode).labels.size)
        AbstractInsnNode.LOOKUPSWITCH_INSN -> lookupSwitchUnits((instruction as LookupSwitchInsnNode).labels.size)
        else -> 0
    }
}

internal class ProbeMethod(
    parameters: List<String> = emptyList(),
    result: String = "I",
    siteRecorder: SiteRecorder? = null,
) {

    private val symbols = ClassSymbols()

    private val klass = Klaas { classFileVersion = CLASS_FILE_VERSION }.beginClass(symbols.classType(PROBE_CLASS))

    val code = klass.beginStaticMethod(symbols.method(MethodRef(PROBE_CLASS, PROBE_METHOD, parameters, result)), maxCodeBytes = Int.MAX_VALUE)

    val emit = Emitter(code, symbols, code.locals(), siteRecorder = siteRecorder)

    private var finished: ByteArray? = null

    fun finish(): ByteArray {
        val bytes = finished
        if (bytes != null) {
            return bytes
        }
        code.finish()
        return klass.finish().also { written -> finished = written }
    }

    fun method(): MethodNode {
        val node = ClassNode()
        ClassReader(finish()).accept(node, ClassReader.EXPAND_FRAMES)
        return node.methods.single { method -> method.name == PROBE_METHOD }
    }

    fun measured(): MeasuredMethod {
        return measuredMethods(finish()).single()
    }

    fun load(): Method {
        val generated = Generated()
        generated.classFile(internalName(PROBE_CLASS), finish())
        val loaded = Class.forName(internalName(PROBE_CLASS).replace('/', '.'), true, GeneratedClassLoader(generated))
        return loaded.declaredMethods.single { method -> method.name == PROBE_METHOD }
    }

    companion object {
        const val PROBE_CLASS = "Lchasm/probe/Probe;"
        private const val PROBE_METHOD = "probe"
    }
}

internal class ScratchProbe(
    result: String,
    siteRecorder: SiteRecorder? = null,
) {

    val probe = ProbeMethod(listOf(OBJECT_TYPE, CONTEXT_TYPE, "I"), result, siteRecorder)

    val emit = probe.emit

    val context: LowerContext

    val locals: Locals

    init {
        val module = decodeModule(fixture(SCRATCH_FIXTURE))
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val lowering = classModuleContext(module, code, ModuleDeclarationsFactory(module), JvmOptions(), availableParallelProcessors())
        val plan = lowering.functionPlanner(FunctionWorkspace()).plan(code.functions.first())
        val flow = plan.kinds(FrameEntry.Restored)
        val kinds = LocalKinds(flow)
        val facts = FunctionFacts(lowering, plan, ProbeMethod.PROBE_CLASS)
        locals = FlowLocalAssigner(OBJECT_TYPE, kinds, flow, plan.frame.frameSlots).assign(emptyList(), IntArray(0), MemoryMode.Helper, callLaneWords = 0)
        context = LowerContext(facts, kinds, locals, emit, ProbeMethod.PROBE_CLASS, facts.constants)
    }

    fun holdFrameLocals() {
        emit.insn(Instruction.PushNull)
        emit.store(LocalKind.Reference, locals.frameArray)
        emit.long(0L)
        emit.store(LocalKind.Long, locals.frameSaved)
        emit.int(0)
        emit.store(LocalKind.Int, locals.frameBase)
    }

    fun readFrameLocals() {
        emit.load(LocalKind.Reference, locals.frameArray)
        emit.insn(Instruction.Pop)
        emit.load(LocalKind.Long, locals.frameSaved)
        emit.insn(Instruction.Pop2)
        emit.load(LocalKind.Int, locals.frameBase)
        emit.insn(Instruction.Pop)
    }

    fun run(): Any? {
        return probe.load().invoke(null, null, null, 0)
    }

    private companion object {
        const val SCRATCH_FIXTURE = "late_overflow"
    }
}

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
        return ClassUnitWriter(ClassWorkerState(context), lowerer, chunkGroups = null)
    }
}
