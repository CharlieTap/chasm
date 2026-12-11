package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.BUFFER_I32_LOAD
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.DexUnitSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.compiler.backend.shape.ShapeEvent
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.config.fuel
import io.github.charlietap.klaas.ClassBuilder
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CorpusCensusTest {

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
            for ((artifact, memory, sizeCounter) in CENSUS_TARGETS) {
                for ((configuration, runtime) in SHAPE_CONFIGURATIONS) {
                    val options = JvmOptions(
                        entryClass = CENSUS_CLASS,
                        runtime = runtime,
                        memory = memory,
                        sizeCounter = sizeCounter,
                        target = artifact,
                    )
                    ledger.module = "$name\t${artifact.name.lowercase()}/$configuration"
                    lines += ShapeCensus(name, "${artifact.name.lowercase()}/$configuration", ledger).lines(module, options)
                }
            }
        }

        val output = File(System.getProperty("user.dir"), "build/codegen/shapes.tsv")
        output.parentFile.mkdirs()
        output.writeText(lines.joinToString("\n", postfix = "\n"))
        File(output.parentFile, "shape-ledger.tsv").writeText(ledger.events.joinToString("\n", prefix = "$LEDGER_COLUMNS\n", postfix = "\n"))
        println("SHAPES modules=${modules.size} lines=${lines.size - 1} output=$output")
    }

    @Test
    fun `stack traces add no buffer helper calls on HotSpot`() {

        val root = System.getProperty("codegen.shapes")?.let(::File) ?: return
        val modules = root.walkTopDown().filter { file -> file.extension == "wasm" }.sortedBy { file -> file.path }.toList()
        assertTrue(modules.isNotEmpty(), "no corpus modules under $root")

        val bufferOwner = BUFFER_I32_LOAD.owner.removePrefix("L").removeSuffix(";")
        var compared = 0
        for (file in modules) {
            val name = file.relativeTo(root).invariantSeparatorsPath
            val module = runCatching { decodeModule(file.readBytes()) }.getOrNull() ?: continue
            val counts = listOf(false, true).map { stacktraces ->
                val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = stacktraces, devirtualiseIndirectCalls = true)
                    .getOrElse { return@map null }
                val options = JvmOptions(
                    entryClass = CENSUS_CLASS,
                    runtime = RuntimeConfig(stacktraces = stacktraces),
                    memory = MemoryLowering.BYTE_BUFFER,
                    target = ArtifactTarget.HOTSPOT,
                )
                val sealed = runCatching { lowerModule(module, code, options) }.getOrNull() ?: return@map null
                sealed.classFiles.sumOf { classFile ->
                    val node = ClassNode()
                    ClassReader(classFile.bytes).accept(node, 0)
                    node.methods.sumOf { method -> method.instructions.count { instruction -> instruction is MethodInsnNode && instruction.owner == bufferOwner } }
                }
            }

            assertEquals(counts[0], counts[1], name)
            if (counts[0] != null) {
                compared++
            }
        }

        assertTrue(compared > 0, "no corpus module lowered")
    }
}

private class ShapeCensus(
    private val moduleName: String,
    private val configuration: String,
    private val ledger: ShapeLedger,
) {

    private val functionShapes = HashMap<Int, String>()

    fun lines(
        module: Module,
        options: JvmOptions,
    ): List<String> {

        val runtime = options.runtime
        val devirtualise = !runtime.stacktraces && runtime.limits.cpu !is CpuLimits.Metered && !runtime.interrupts
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = runtime.stacktraces, devirtualiseIndirectCalls = devirtualise)
            .getOrElse { failure -> return listOf("$moduleName\t$configuration\t-\tuncompilable\t0\t${oneLine(failure.toString())}") }

        val lowered = runCatching { lowerResult(module, code, options, backend = LoweringBackend(ClassBackend(options), FunctionLowerer(::lower))) }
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
        lowering: ClassModuleContext,
        worker: ClassWorkerState,
        klass: ClassBuilder,
        planner: FunctionPlanner,
        function: CirFunction,
        method: MethodRef,
    ): FunctionResult {

        val result = ShapingFunctionLowerer(ledger = ledger).lower(lowering, worker, klass, planner, function, method)

        functionShapes[function.index.index] = when (result) {
            is FunctionResult.Rejected -> "rejected\t0\t${oneLine(result.reason)}"
            is FunctionResult.Lowered -> {
                val chunks = result.methods.mapNotNull { generated -> generated.chunk }.sortedBy { chunk -> chunk.start }
                if (chunks.isEmpty()) {
                    "whole\t0\t"
                } else {
                    "split\t0\t${chunks.joinToString("; ", transform = ::describe)}"
                }
            }
        }

        return result
    }

    private fun describe(chunk: ChunkShape): String {

        val entries = chunk.entries.joinToString(",") { entry -> "$entry@${chunk.continuations.id(entry)}" }
        val exits = chunk.exits.sorted().joinToString(",") { exit -> "$exit@${chunk.continuations.id(exit)}" }

        return "${chunk.start}-${chunk.end} entries=$entries exits=$exits"
    }
}

private class CountingShapeLedger : ShapeLedger {

    val events = ArrayList<String>()

    var module = ""

    override fun record(
        function: FunctionIndex,
        event: ShapeEvent,
        size: Int,
    ) {
        events += "$module\tf${function.index}\t$event\t$size"
    }
}

private const val LEDGER_COLUMNS = "module\tconfiguration\tfunction\tevent\tsize"

private data class CensusTarget(
    val artifact: ArtifactTarget,
    val memory: MemoryLowering,
    val sizeCounter: SizeCounter,
)

private fun oneLine(text: String): String {
    return text.replace(WHITESPACE, " ")
}

private val WHITESPACE = Regex("\\s+")

private const val CENSUS_CLASS = "chasm.census.WasmModule"

private const val SHAPE_COLUMNS = "module\tconfiguration\tfunction\tshape\torphans\tchunks"

private val CENSUS_TARGETS = listOf(
    CensusTarget(ArtifactTarget.HOTSPOT, MemoryLowering.BYTE_BUFFER, BytecodeSizeCounter()),
    CensusTarget(ArtifactTarget.ART, MemoryLowering.UNSAFE, DexUnitSizeCounter()),
)

private val SHAPE_CONFIGURATIONS = listOf(
    "default" to RuntimeConfig(),
    "stacktraces" to RuntimeConfig(stacktraces = true),
    "gcheap" to RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 16.MB))),
    "fuel" to RuntimeConfig(interrupts = true, limits = Limits(cpu = CpuLimits.Metered(1_000_000.fuel))),
)
