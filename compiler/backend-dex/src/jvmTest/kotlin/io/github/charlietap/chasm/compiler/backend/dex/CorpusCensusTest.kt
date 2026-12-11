package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionAnalysis
import io.github.charlietap.chasm.compiler.backend.dex.binding.BatchConstants
import io.github.charlietap.chasm.compiler.backend.dex.lower.RegisterHomes
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds
import io.github.charlietap.chasm.compiler.backend.shape.EmittedMethod
import io.github.charlietap.chasm.compiler.backend.shape.FunctionEmitter
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.FunctionShaper
import io.github.charlietap.chasm.compiler.backend.shape.MeasuredCutSizes
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.OwnerChunkCompletion
import io.github.charlietap.chasm.compiler.backend.shape.PlannedChunk
import io.github.charlietap.chasm.compiler.backend.shape.ShapeEvent
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.WholeAttempt
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.config.fuel
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexFragment
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CorpusCensusTest {

    @Test
    fun `every corpus module generates`() {
        if (System.getProperty("codegen.census") != "true") return
        val root = File(System.getProperty("user.dir"), "../../chasm/build/wasm-corpus-resources/corpus")
        val modules = root.walkTopDown().filter { it.extension == "wasm" }.sortedBy { it.path }.toList()
        assertTrue(modules.isNotEmpty(), "no corpus modules under $root: run :chasm:prepareCorpusResources first")
        val failures = ArrayList<String>()
        var bytes = 0L
        for (file in modules) {
            val split = System.getProperty("codegen.split")?.toInt()
            for (options in listOf(DexOptions(splitInstructions = split), DexOptions(byteArrayBaseOffset = 16L, splitInstructions = split))) {
                try {
                    bytes += generate(decodeModule(file.readBytes()), options).dex.sumOf { it.size }
                } catch (unsupported: LoweringFailed) {
                    failures += "${file.relativeTo(root)}: ${unsupported.message}"
                } catch (failure: Throwable) {
                    failures += "${file.relativeTo(root)}: ${failure::class.simpleName}: ${failure.message?.take(300)}"
                }
            }
        }
        println("CENSUS modules=${modules.size} failed=${failures.size} dex=${bytes / 1024}K")
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `corpus generation is deterministic`() {
        val root = System.getProperty("codegen.determinism")?.let(::File) ?: return
        val modules = root.walkTopDown().filter { it.extension == "wasm" }.sortedBy { it.path }.toList()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val differing = ArrayList<String>()
        for (file in modules.shuffled()) {
            val options = DexOptions(byteArrayBaseOffset = 16L)
            val first = runCatching { generate(decodeModule(file.readBytes()), options).dex }.getOrNull() ?: continue
            val second = generate(decodeModule(file.readBytes()), options).dex
            if (first.size != second.size || first.indices.any { index -> !first[index].contentEquals(second[index]) }) {
                differing += file.name
            }
        }
        for (file in modules) {
            val options = DexOptions(byteArrayBaseOffset = 16L)
            val dex = runCatching { generate(decodeModule(file.readBytes()), options).dex }.getOrNull() ?: continue
            dex.forEach(digest::update)
        }
        println("DETERMINISM modules=${modules.size} differing=$differing digest=${digest.digest().joinToString("") { "%02x".format(it) }}")
        assertEquals(emptyList(), differing)
    }

    @Test
    fun `corpus function shapes`() {

        val root = System.getProperty("codegen.shapes")?.let(::File) ?: return
        val modules = root.walkTopDown().filter { file -> file.extension == "wasm" }.sortedBy { file -> file.path }.toList()
        assertTrue(modules.isNotEmpty(), "no corpus modules under $root")

        val lines = arrayListOf(SHAPE_COLUMNS)
        val ledger = CountingShapeLedger()
        for (file in modules) {
            val name = file.relativeTo(root).invariantSeparatorsPath.removeSuffix(".wasm")
            val module = runCatching { decodeModule(file.readBytes()) }.getOrNull()
            if (module == null) {
                lines += "$name\t-\t-\tundecodable\t0\t"
                continue
            }
            for ((configuration, runtime) in SHAPE_CONFIGURATIONS) {
                lines += ShapeCensus(name, "dex/$configuration", ledger).lines(module, runtime)
            }
        }

        val output = File(System.getProperty("user.dir"), "build/codegen/shapes.tsv")
        output.parentFile.mkdirs()
        output.writeText(lines.joinToString("\n", postfix = "\n"))
        File(output.parentFile, "shape-ledger.tsv").writeText(ledger.events.joinToString("\n", prefix = "$LEDGER_COLUMNS\n", postfix = "\n"))
        println("SHAPES modules=${modules.size} lines=${lines.size - 1} output=$output")
    }

    @Test
    fun `moonbit lunaboy f23 and f72 lower whole`() {

        val root = System.getProperty("codegen.shapes")?.let(::File) ?: return
        val file = root.walkTopDown().single { candidate -> candidate.name == "moonbit_lunaboy.wasm" }
        val lines = ShapeCensus("moonbit_lunaboy", "dex/default", CountingShapeLedger()).lines(decodeModule(file.readBytes()), RuntimeConfig())

        listOf("f23", "f72").forEach { function ->
            val line = lines.single { candidate -> candidate.split('\t')[2] == function }
            assertEquals("whole", line.split('\t')[3], line)
        }
    }

    @Test
    fun `corpus runtime sites`() {
        val root = System.getProperty("codegen.sites")?.let(::File) ?: return
        val modules = root.walkTopDown().filter { it.extension == "wasm" }.sortedBy { it.path }.toList()
        val census = SiteCensus()
        for (file in modules) {
            val module = runCatching { decodeModule(file.readBytes()) }.getOrNull() ?: continue
            val dex = runCatching { generate(module, DexOptions(byteArrayBaseOffset = 16L)) }.getOrNull() ?: continue
            census.module(dex.dex)
        }
        census.report().forEach { line -> println("SITES $line") }
    }
}

private class ShapeCensus(
    private val moduleName: String,
    private val configuration: String,
    private val ledger: CountingShapeLedger,
) {

    private val functionShapes = HashMap<Int, String>()

    fun lines(
        module: Module,
        runtime: RuntimeConfig,
    ): List<String> {

        val devirtualise = !runtime.stacktraces && runtime.limits.cpu !is CpuLimits.Metered && !runtime.interrupts
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = runtime.stacktraces, devirtualiseIndirectCalls = devirtualise)
            .getOrElse { failure -> return listOf("$moduleName\t$configuration\t-\tuncompilable\t0\t${oneLine(failure.toString())}") }
        val options = DexOptions(entryClass = CENSUS_CLASS, runtime = runtime, byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET)

        ledger.module = "$moduleName\t$configuration"
        val lowered = runCatching { lowerResult(module, code, options, backend = LoweringBackend(DexBackend(options), FunctionLowerer(::lower))) }
        val thrown = lowered.exceptionOrNull()
        if (thrown != null) {
            return listOf("$moduleName\t$configuration\t-\tfailed\t0\t${thrown::class.simpleName}: ${oneLine(thrown.message.orEmpty())}")
        }
        val failure = lowered.getOrNull()?.getError()
        if (failure != null && failure !is CompileFailure.Functions) {
            return listOf("$moduleName\t$configuration\t-\tfailed\t0\t${failure::class.simpleName}: ${oneLine(LoweringFailed(failure).message.orEmpty())}")
        }

        return functionShapes.keys.sorted().map { function ->
            "$moduleName\t$configuration\tf$function\t${functionShapes.getValue(function)}"
        }
    }

    private fun lower(
        lowering: DexWorkerState,
        function: CirFunction,
        file: DexFile,
        code: ClassBuilder,
    ): FunctionOutcome {

        val chunks = RecordingChunkEmitters(DexChunkEmitters(lowering, lowering.profile.limits))
        val limits = lowering.profile.limits
        val forced = lowering.options.splitInstructions
        val chunkPlanner = ChunkPlanner(limits, DexChunkNames(lowering), ChunkFramePlanner(limits, lowering.summarizer), forced)
        val emitter = TimedFunctionEmitter(DexFunctionEmitter(lowering, limits, BatchOutput(file, code), RegisterHomesAssigner(), chunks), ledger)
        val shaper = FunctionShaper(
            planner = lowering.functionPlanner,
            limits = limits,
            cutSizes = MeasuredCutSizes(),
            policy = DexShapePolicy(limits, forcedSplit = forced != null),
            chunkPlanner = chunkPlanner,
            emitter = emitter,
            completion = OwnerChunkCompletion(chunkPlanner, NoChunkHelpers(), ledger),
            ledger = ledger,
            recordsSites = lowering.options.stacktraces,
        )

        chunks.recorded.clear()
        val outcome = shaper.shape(function)
        val reason = (outcome as? FunctionOutcome.Rejected)?.reason
        val chunkSites = (outcome as? FunctionOutcome.Emitted)?.takeIf { emitted -> emitted.methods.size > 1 }?.sites
        val recorded = chunks.recorded.values.sortedBy { chunk -> chunk.start }
        functionShapes[function.index.index] = when {
            reason != null -> "rejected\t0\t${oneLine(reason)}"
            chunkSites == null -> "whole\t0\t"
            else -> "split\t${chunkSites.size - recorded.size}\t${recorded.joinToString("; ") { chunk -> chunk.text }}"
        }

        return outcome
    }
}

private class RecordedChunk(
    val start: Int,
    val text: String,
)

private class RecordingChunkEmitters(
    private val emitters: ChunkEmitterFactory,
) : ChunkEmitterFactory {

    val recorded = HashMap<Int, RecordedChunk>()

    override fun emitter(
        code: ClassBuilder,
        owner: String,
        constants: BatchConstants,
    ): ChunkEmitter {
        return RecordingChunkEmitter(emitters.emitter(code, owner, constants), recorded)
    }
}

private class RecordingChunkEmitter(
    private val emitter: ChunkEmitter,
    private val recorded: MutableMap<Int, RecordedChunk>,
) : ChunkEmitter {

    override fun emit(
        analysis: FunctionAnalysis,
        homes: RegisterHomes?,
        planned: PlannedChunk,
        continuations: ContinuationIds,
    ): SplitChunk? {

        val emitted = emitter.emit(analysis, homes, planned, continuations) ?: return null
        val chunk = emitted.chunk
        val entries = chunk.entries.joinToString(",") { entry -> "$entry@${chunk.continuation(entry)}" }
        val exits = (chunk.exits + chunk.dynamicExits).sorted().joinToString(",") { exit -> "$exit@${chunk.continuation(exit)}" }
        recorded[planned.ordinal] = RecordedChunk(chunk.start, "${chunk.start}-${chunk.end} entries=$entries exits=$exits")

        return emitted
    }
}

internal class CountingShapeLedger : ShapeLedger {

    val events = ArrayList<String>()

    var module = ""

    override fun record(
        function: FunctionIndex,
        event: ShapeEvent,
        size: Int,
    ) {
        events += "$module\tf${function.index}\t$event\t$size"
    }

    fun attempt(
        function: FunctionIndex,
        memory: MemoryMode,
        nanos: Long,
        decision: String,
    ) {
        events += "$module\tf${function.index}\tattempt $memory $decision\t$nanos"
    }
}

private class TimedFunctionEmitter(
    private val delegate: FunctionEmitter<DexFragment>,
    private val ledger: CountingShapeLedger,
) : FunctionEmitter<DexFragment> by delegate {

    private val threads = ManagementFactory.getThreadMXBean()

    override fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt {

        val before = threads.currentThreadCpuTime
        val attempt = delegate.whole(plan, memory)
        val nanos = threads.currentThreadCpuTime - before
        val function = plan.function.index
        if (attempt !is WholeAttempt.Emitted) {
            ledger.attempt(function, memory, nanos, attempt::class.simpleName.orEmpty())
            return attempt
        }

        return WholeAttempt.Emitted(TimedEmittedMethod(attempt.method, ledger, function, memory, nanos))
    }
}

private class TimedEmittedMethod(
    private val delegate: EmittedMethod,
    private val ledger: CountingShapeLedger,
    private val function: FunctionIndex,
    private val memory: MemoryMode,
    private val nanos: Long,
) : EmittedMethod by delegate {

    override fun keep(): MethodRef {
        ledger.attempt(function, memory, nanos, "kept")
        return delegate.keep()
    }

    override fun discard() {
        ledger.attempt(function, memory, nanos, "discarded")
        delegate.discard()
    }
}

private fun oneLine(text: String): String {
    return text.replace(WHITESPACE, " ")
}

private val WHITESPACE = Regex("\\s+")

private const val CENSUS_CLASS = "chasm.census.WasmModule"

private const val LEDGER_COLUMNS = "module\tconfiguration\tfunction\tevent\tsize"

private const val SHAPE_COLUMNS = "module\tconfiguration\tfunction\tshape\torphans\tchunks"

private val SHAPE_CONFIGURATIONS = listOf(
    "default" to RuntimeConfig(),
    "stacktraces" to RuntimeConfig(stacktraces = true),
    "gcheap" to RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 16.MB))),
    "fuel" to RuntimeConfig(interrupts = true, limits = Limits(cpu = CpuLimits.Metered(1_000_000.fuel))),
)

private class SiteCensus {

    private val files = ArrayList<Int>()
    private val classes = HashMap<String, Long>()
    private val methods = HashMap<String, Long>()
    private val units = HashMap<String, Long>()
    private val instructions = HashMap<String, Long>()
    private val sites = HashMap<String, Long>()
    private val members = HashMap<String, Long>()
    private var dexBytes = 0L

    fun module(dex: List<ByteArray>) {
        files += dex.size
        for (bytes in dex) {
            dexBytes += bytes.size
            for (type in DexBackedDexFile(Opcodes.forApi(26), bytes).classes) {
                val role = role(type.type)
                classes.merge(role, 1L, Long::plus)
                for (method in type.methods) {
                    methods.merge(role, 1L, Long::plus)
                    val implementation = method.implementation ?: continue
                    for (instruction in implementation.instructions) {
                        units.merge(role, instruction.codeUnits.toLong(), Long::plus)
                        instructions.merge(role, 1L, Long::plus)
                        val kind = kind(instruction.opcode.name) ?: continue
                        sites.merge("$role $kind", 1L, Long::plus)
                        if (role != "code" || instruction !is ReferenceInstruction) continue
                        val member = when (val reference = instruction.reference) {
                            is MethodReference -> "${reference.definingClass.substringAfterLast('/')}.${reference.name}"
                            is FieldReference -> "${reference.definingClass.substringAfterLast('/')}.${reference.name}"
                            else -> reference.toString().substringAfterLast('/')
                        }
                        members.merge("$kind $member", 1L, Long::plus)
                    }
                }
            }
        }
    }

    fun report(): List<String> {
        files.sort()
        val lines = ArrayList<String>()
        lines += "modules=${files.size} dexFiles=${files.sum()} median=${files[files.size / 2]} " +
            "p90=${files[files.size * 9 / 10]} max=${files.last()} dexBytes=${dexBytes / 1024}K"
        for (role in classes.keys.sorted()) {
            lines += "role=$role classes=${classes[role]} methods=${methods[role]} " +
                "instructions=${instructions[role] ?: 0} units=${units[role] ?: 0}"
        }
        for ((key, count) in sites.entries.sortedWith(compareBy({ it.key.substringBefore(' ') }, { -it.value }))) {
            val role = key.substringBefore(' ')
            val per = count * 1000.0 / (instructions[role] ?: 1L)
            lines += "%-30s %10d per1k=%.1f".format(key, count, per)
        }
        val code = instructions["code"] ?: 1L
        for ((member, count) in members.entries.sortedByDescending { it.value }.take(40)) {
            lines += "member %-60s %9d per1k=%.2f".format(member, count, count * 1000.0 / code)
        }
        return lines
    }

    private fun role(type: String): String = when {
        type.contains("/Code") -> "code"
        type.contains("/Entry") -> "entry"
        type.contains("/Install") -> "install"
        type.contains("/Sig") -> "sig"
        else -> "other"
    }

    private fun kind(name: String): String? = when {
        name.startsWith("invoke-static") -> "invoke-static"
        name.startsWith("invoke-virtual") -> "invoke-virtual"
        name.startsWith("invoke-interface") -> "invoke-interface"
        name.startsWith("invoke-direct") -> "invoke-direct"
        name.startsWith("iget") -> "iget"
        name.startsWith("iput") -> "iput"
        name.startsWith("sget") || name.startsWith("sput") -> "static-field"
        name == "check-cast" -> "check-cast"
        name == "instance-of" -> "instance-of"
        name.startsWith("new-instance") -> "new-instance"
        name.startsWith("new-array") || name.startsWith("filled-new-array") -> "new-array"
        name.startsWith("const-class") || name.startsWith("const-string") -> "const-ref"
        else -> null
    }
}
