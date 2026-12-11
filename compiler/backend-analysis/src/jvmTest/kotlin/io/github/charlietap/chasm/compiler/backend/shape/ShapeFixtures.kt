package io.github.charlietap.chasm.compiler.backend.shape

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.function.AggregatePlanner
import io.github.charlietap.chasm.compiler.backend.function.CallPlanner
import io.github.charlietap.chasm.compiler.backend.function.CatchPlanner
import io.github.charlietap.chasm.compiler.backend.function.DataflowSlotKindAnalyzer
import io.github.charlietap.chasm.compiler.backend.function.EdgeTransfersBuilder
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.LivenessSolver
import io.github.charlietap.chasm.compiler.backend.function.MAX_LIVENESS_WORDS
import io.github.charlietap.chasm.compiler.backend.function.MemoryAccessPlanner
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.compiler.backend.function.SignatureIds
import io.github.charlietap.chasm.compiler.backend.function.ZeroSizeEstimator
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator

internal class ShapeFixture(name: String) {

    val module: Module = decode(name)

    val code: CirModule = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    val function: CirFunction = code.functions.first()

    fun planner(): FunctionPlanner {

        val spaces = ModuleIndexSpaces(module)
        val analysis = CallEffects(code, spaces, code.functions.map(FunctionSummarizer(spaces, ReferenceTests(module.definedTypes))::summarize))

        return FunctionPlanner(
            spaces = spaces,
            usesExceptions = false,
            memoryMode = MemoryMode.Helper,
            slotKinds = DataflowSlotKindAnalyzer(),
            callPlanner = CallPlanner(spaces, analysis, SignatureIds(IntArray(spaces.typeCount) { SignatureId.NONE }), elidesDeadRefresh = false),
            catchPlanner = CatchPlanner(spaces),
            memoryAccessPlanner = MemoryAccessPlanner(spaces),
            aggregatePlanner = AggregatePlanner(),
            edgeTransfersBuilder = EdgeTransfersBuilder(spaces),
            livenessSolver = LivenessSolver(MAX_LIVENESS_WORDS),
            sizeEstimator = ZeroSizeEstimator(),
            workspace = FunctionWorkspace(),
        )
    }

    fun frames(limits: MethodLimits): ChunkFramePlanner {
        return ChunkFramePlanner(limits, FunctionSummarizer(ModuleIndexSpaces(module), ReferenceTests(module.definedTypes)))
    }

    fun plan(): FunctionPlan {
        return planner().plan(function)
    }

    private fun decode(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, decoded).getOrThrow { error -> IllegalStateException(error.toString()) }
    }
}

internal fun methodLimits(
    chunkGroupInstructions: Int = Int.MAX_VALUE,
): MethodLimits {
    return MethodLimits(
        method = METHOD_LIMIT,
        chunk = CHUNK_LIMIT,
        chunkOverhead = 0,
        chunkInstructions = CHUNK_INSTRUCTIONS,
        chunkGroupInstructions = chunkGroupInstructions,
        chunkTableExits = CHUNK_TABLE_EXITS,
        dispatcher = METHOD_LIMIT,
        homes = HOMES,
        frame = HOMES,
        guard = GUARD,
    )
}

internal fun sizes(
    total: Int,
    instructions: Int,
): MethodSizes {
    return MethodSizes(total, IntArray(instructions + 1), inlineAccess = 0)
}

internal class TestChunkNames : ChunkNames {

    override fun owner(function: CirFunction): String {
        return OWNER
    }

    override fun group(
        function: CirFunction,
        group: Int,
    ): String {
        return "LGroup$group;"
    }

    override fun chunk(
        owner: String,
        function: CirFunction,
        ordinal: Int,
    ): MethodRef {
        return MethodRef(owner, "f${function.index.index}\$c$ordinal", emptyList(), "I")
    }
}

internal class TestMethod(
    override val sizes: MethodSizes,
    private val name: String,
    override val sites: MethodSites = MethodSites.EMPTY,
) : EmittedMethod {

    var kept = 0

    var discarded = 0

    override fun keep(): MethodRef {
        kept++
        return MethodRef(OWNER, name, emptyList(), "V")
    }

    override fun discard() {
        discarded++
    }
}

internal class TestEmitter(
    private val attempts: ArrayDeque<WholeAttempt> = ArrayDeque(),
    private val overflows: (round: Int, chunk: PlannedChunk) -> Boolean = { _, _ -> false },
    private val frameCosts: (chunk: PlannedChunk) -> Int = { _ -> 1 },
) : FunctionEmitter<Nothing> {

    val wholeCalls = ArrayList<MemoryMode>()

    val chunkCalls = ArrayList<List<Int>>()

    var dispatched: List<CompletedChunk>? = null

    var finalPlan: ChunkPlan? = null

    override fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt {
        wholeCalls += memory
        return attempts.removeFirst()
    }

    override fun chunks(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<Nothing> {

        chunkCalls += group.chunks.map { chunk -> chunk.ordinal }
        val completed = ArrayList<CompletedChunk>()
        val cuts = ArrayList<CutRequest>()
        for (chunk in group.chunks) {
            if (overflows(chunks.round, chunk)) {
                cuts += CutRequest(chunk, measured = 0)
            } else {
                completed += CompletedChunk(chunk.ordinal, chunk.method, frameCosts(chunk), MethodSites.EMPTY)
            }
        }

        return ChunkResult.Emitted(group, completed, cuts, code = null, facts = null)
    }

    override fun dispatcher(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<Nothing>>,
    ): DispatcherResult {
        dispatched = completed
        finalPlan = chunks
        return DispatcherResult.Emitted(MethodRef(OWNER, "f${plan.function.index.index}", emptyList(), "V"))
    }
}

internal class TestPolicy(
    private val attempts: Boolean,
    private val shape: Shape,
) : ShapePolicy {

    override fun attemptsWhole(plan: FunctionPlan): Boolean {
        return attempts
    }

    override fun shape(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): Shape {
        return shape
    }
}

internal const val OWNER = "LOwner;"

internal const val METHOD_LIMIT = 100

private const val CHUNK_LIMIT = 50

private const val CHUNK_INSTRUCTIONS = 3_000

private const val CHUNK_TABLE_EXITS = 16

private const val HOMES = 65_535

private const val GUARD = 200
