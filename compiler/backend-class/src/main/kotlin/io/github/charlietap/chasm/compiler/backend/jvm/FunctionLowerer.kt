package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.gc.UnsupportedShape
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.function.FrameEntry
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlanner
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES
import io.github.charlietap.chasm.compiler.backend.jvm.abi.chunkClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionName
import io.github.charlietap.chasm.compiler.backend.jvm.binding.FunctionConstants
import io.github.charlietap.chasm.compiler.backend.jvm.binding.LongsField
import io.github.charlietap.chasm.compiler.backend.jvm.lower.CHUNK_ARGUMENTS
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Chunk
import io.github.charlietap.chasm.compiler.backend.jvm.lower.ChunkMethod
import io.github.charlietap.chasm.compiler.backend.jvm.lower.ENTRY_BITS
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.FlowLocalAssigner
import io.github.charlietap.chasm.compiler.backend.jvm.lower.FunctionFacts
import io.github.charlietap.chasm.compiler.backend.jvm.lower.LocalAssigner
import io.github.charlietap.chasm.compiler.backend.jvm.lower.LocalKinds
import io.github.charlietap.chasm.compiler.backend.jvm.lower.LowerContext
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Unsupported
import io.github.charlietap.chasm.compiler.backend.jvm.lower.chunkDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.lower.chunkName
import io.github.charlietap.chasm.compiler.backend.jvm.lower.finishLocals
import io.github.charlietap.chasm.compiler.backend.jvm.lower.frameCost
import io.github.charlietap.chasm.compiler.backend.jvm.lower.lowerChunkBody
import io.github.charlietap.chasm.compiler.backend.jvm.lower.lowerDispatcher
import io.github.charlietap.chasm.compiler.backend.jvm.lower.lowerFunctionBody
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkNames
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.CompletedChunk
import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds
import io.github.charlietap.chasm.compiler.backend.shape.CutRequest
import io.github.charlietap.chasm.compiler.backend.shape.DispatcherResult
import io.github.charlietap.chasm.compiler.backend.shape.EmittedMethod
import io.github.charlietap.chasm.compiler.backend.shape.FunctionEmitter
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.FunctionShaper
import io.github.charlietap.chasm.compiler.backend.shape.MeasuredCutSizes
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.OwnerChunkCompletion
import io.github.charlietap.chasm.compiler.backend.shape.PlannedChunk
import io.github.charlietap.chasm.compiler.backend.shape.Refusal
import io.github.charlietap.chasm.compiler.backend.shape.Shape
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.ShapePolicy
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.WholeAttempt
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TryCatchBlockNode

internal fun interface FunctionLowerer {
    fun lower(
        module: ClassModuleContext,
        planner: FunctionPlanner,
        function: CirFunction,
        method: MethodRef,
    ): FunctionResult
}

internal class GeneratedMethod(
    val owner: String?,
    val node: MethodNode,
    val chunk: ChunkShape?,
    val boundFields: Collection<BoundField>,
    val longsFields: Collection<LongsField>,
)

internal class ChunkShape(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    val exits: IntArray,
    val continuationIds: IntArray,
)

internal sealed interface FunctionResult {

    class Lowered(
        val methods: List<GeneratedMethod>,
        val outcome: FunctionOutcome.Emitted,
        val staged: List<StagedCode<Nothing>>,
    ) : FunctionResult

    class Rejected(
        val reason: String,
    ) : FunctionResult
}

internal class ShapingFunctionLowerer(
    private val helpers: ChunkHelpers<Nothing> = NoChunkHelpers(),
    private val ledger: ShapeLedger = SilentShapeLedger(),
) : FunctionLowerer {

    override fun lower(
        module: ClassModuleContext,
        planner: FunctionPlanner,
        function: CirFunction,
        method: MethodRef,
    ): FunctionResult {

        val limits = module.profile.limits
        val forced = module.options.splitInstructions
        val detachedGroupClasses = if (helpers.buildsOnOtherWorkers) DetachedGroupClasses.StagedPerGroup else DetachedGroupClasses.WrittenWithOwner
        val emitter = ClassFunctionEmitter(module, method, limits, detachedGroupClasses)
        val chunkPlanner = ChunkPlanner(limits, ClassChunkNames(module, method), ChunkFramePlanner(limits, FunctionSummarizer(module.declarations, module.referenceTests)), forced)
        val shaper = FunctionShaper(
            planner = planner,
            limits = limits,
            cutSizes = MeasuredCutSizes(),
            policy = ClassShapePolicy(limits, forcedSplit = forced != null),
            chunkPlanner = chunkPlanner,
            emitter = emitter,
            completion = OwnerChunkCompletion(chunkPlanner, helpers, ledger),
            ledger = ledger,
        )

        return when (val outcome = shaper.shape(function)) {
            is FunctionOutcome.Rejected -> FunctionResult.Rejected(outcome.reason)
            is FunctionOutcome.Emitted -> FunctionResult.Lowered(emitter.generated(), outcome, emitter.staged())
        }
    }
}

internal class ClassShapePolicy(
    private val limits: MethodLimits,
    private val forcedSplit: Boolean,
) : ShapePolicy {

    override fun attemptsWhole(plan: FunctionPlan): Boolean {
        return true
    }

    override fun shape(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): Shape {

        if (forcedSplit) {
            return Shape.Split
        }

        return if (sizes.total <= limits.method) Shape.Whole else Shape.Split
    }
}

internal class ClassChunkNames(
    private val module: ClassModuleContext,
    private val method: MethodRef,
) : ChunkNames {

    override fun owner(function: CirFunction): String {
        return method.owner
    }

    override fun group(
        function: CirFunction,
        group: Int,
    ): String {
        return chunkClassDescriptor(module.entryPath, function.index.index, group)
    }

    override fun chunk(
        owner: String,
        function: CirFunction,
        ordinal: Int,
    ): MethodRef {
        return MethodRef(owner, chunkName(method.name, ordinal), listOf(module.bindingType, CONTEXT_TYPE, "I") + CHUNK_ARGUMENTS, "I")
    }
}

internal enum class DetachedGroupClasses {
    WrittenWithOwner,
    StagedPerGroup,
}

internal class ClassFunctionEmitter(
    private val module: ClassModuleContext,
    private val method: MethodRef,
    private val limits: MethodLimits,
    private val detachedGroupClasses: DetachedGroupClasses,
) : FunctionEmitter<Nothing> {

    private var emission: FunctionEmission? = null

    fun generated(): List<GeneratedMethod> {
        return checkNotNull(emission).generated()
    }

    fun staged(): List<StagedCode<Nothing>> {
        return checkNotNull(emission).staged()
    }

    override fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt {
        return emission(plan).whole(memory)
    }

    override fun chunks(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<Nothing> {
        return emission(plan).chunks(chunks, group)
    }

    override fun dispatcher(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<Nothing>>,
    ): DispatcherResult {
        return emission(plan).dispatcher(chunks, completed, staged)
    }

    private fun emission(plan: FunctionPlan): FunctionEmission {

        val current = emission
        if (current != null && current.plan === plan) {
            return current
        }

        return FunctionEmission(module, plan, method, limits, detachedGroupClasses).also { created -> emission = created }
    }
}

private class FunctionEmission(
    private val module: ClassModuleContext,
    val plan: FunctionPlan,
    private val method: MethodRef,
    private val limits: MethodLimits,
    private val detachedGroupClasses: DetachedGroupClasses,
) {

    private val function = plan.function

    private val frame = plan.frame

    private val table = plan.table

    private val parameterCount = frame.type.params.types.size

    private val slotKindFlow = plan.kinds(FrameEntry.Restored)

    private val sizeCounter = module.options.sizeCounter

    private val facts = FunctionFacts(module, plan)

    private val functionMemory = plan.memory

    private val slotKinds = LocalKinds(slotKindFlow)

    private val resetsSlots: Boolean by lazy(LazyThreadSafetyMode.NONE) {
        val solved = plan.liveness()
        if (solved == null) {
            true
        } else {
            val live = LongArray(solved.words)
            solved.addLiveIn(0, live)
            (parameterCount until frame.frameSlots).any { slot -> live.hasBit(slot) }
        }
    }

    private val localAssigner: LocalAssigner = FlowLocalAssigner(module.bindingType, slotKinds, slotKindFlow, frame.frameSlots)

    private val chunkMethods = HashMap<Int, GeneratedMethod>()

    private var kept: List<GeneratedMethod> = emptyList()

    private var keptStaged: List<StagedCode<Nothing>> = emptyList()

    fun generated(): List<GeneratedMethod> {
        return kept
    }

    fun staged(): List<StagedCode<Nothing>> {
        return keptStaged
    }

    fun whole(memory: MemoryMode): WholeAttempt {
        return rejecting(WholeAttempt::Rejected) {
            val locals = localAssigner.assign(method.parameters.drop(3), IntArray(frame.frameSlots) { slot -> slot }, memory, facts.lanes.valueWords)
            val node = methodNode(method.name, method.descriptor)
            val positionSizes = IntArray(function.instructions.size + 1)
            val context = LowerContext(facts, slotKinds, locals, Emitter(node), method.owner, facts.constants, positionSizes = positionSizes)
            context.lowerFunctionBody(frameCost(locals.upperBound))
            if (locals.size > limits.homes) {
                return WholeAttempt.Refused(Refusal.Homes)
            }
            context.finishLocals()
            context.emit.removeDeadStores(locals.firstLocalAfterParameters)
            val end = close(node)
            val total = settled(node, end, context.emittedSize, limits.method)
            val generated = GeneratedMethod(null, node, null, context.boundFields.values, context.longsFields.values)
            WholeAttempt.Emitted(ClassEmittedMethod(generated, MethodSizes(total, positionSizes, inlineAccess = 0)))
        }
    }

    fun chunks(
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<Nothing> {
        return rejecting<ChunkResult<Nothing>>({ reason -> ChunkResult.Rejected(reason) }) {
            val completed = ArrayList<CompletedChunk>()
            val cuts = ArrayList<CutRequest>()
            val stagedPerGroup = detachedGroupClasses == DetachedGroupClasses.StagedPerGroup && group.detached
            val groupMethods = ArrayList<GeneratedMethod>(group.chunks.size)
            val constants = if (group.detached) FunctionConstants(functionName(function.index.index)) else facts.constants
            for (planned in group.chunks) {
                if (chunks.round == 0 && planned.ordinal in module.options.overflowingChunks) {
                    cuts += CutRequest(planned, measured = 0)
                    continue
                }
                val attempt = chunk(planned, chunks.continuations, constants)
                val lowered = attempt.chunk
                if (lowered == null) {
                    cuts += CutRequest(planned, attempt.length)
                    continue
                }
                lowered.node.name = planned.method.name
                val owner = if (group.detached) group.owner else null
                val shape = if (stagedPerGroup) null else ChunkShape(planned.start, planned.end, planned.entries, lowered.exits, continuationIds(chunks.continuations))
                val generated = GeneratedMethod(owner, lowered.node, shape, lowered.boundFields, lowered.longsFields)
                if (!stagedPerGroup) {
                    chunkMethods[planned.ordinal] = generated
                }
                groupMethods += generated
                completed += CompletedChunk(planned.ordinal, planned.method, lowered.frameCost, lowered.dynamicExits)
            }
            if (stagedPerGroup && cuts.isEmpty()) {
                stagedGroup(group, completed, groupMethods)
            } else {
                ChunkResult.Emitted(group, completed, cuts, code = null, facts = null)
            }
        }
    }

    private fun stagedGroup(
        group: ChunkGroup,
        completed: List<CompletedChunk>,
        methods: List<GeneratedMethod>,
    ): ChunkResult<Nothing> {

        val groupFacts = EmissionFacts(module.plan.binding.fieldCount)
        methods.forEach { generated -> generated.boundFields.forEach(groupFacts::use) }

        val owner = internalName(group.owner)
        val bytes = module.methodsClass(group.owner, public = false, methods)
        val code = StagedCode<Nothing>(generated = listOf(owner), classes = listOf(StagedClass(owner, bytes)))

        return ChunkResult.Emitted(group, completed, cuts = emptyList(), code = code, facts = groupFacts)
    }

    fun dispatcher(
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<Nothing>>,
    ): DispatcherResult {
        return rejecting(DispatcherResult::Rejected) {
            val continuations = chunks.continuations
            val methods = completed.map { chunk -> ChunkMethod(chunk.method.name, chunk.method.owner) }
            val dynamic = completed.flatMap { chunk -> chunk.dynamicExits.asList() }.distinct()
                .associateWith { position -> continuations.id(position) }
            val locals = localAssigner.assign(method.parameters.drop(3), IntArray(0), MemoryMode.Helper, callLaneWords = 0)
            val dispatcher = methodNode(method.name, method.descriptor)
            val slotFrameCost = (frame.frameSlots * 8 + 31) / 32
            val context = LowerContext(facts, slotKinds, locals, Emitter(dispatcher), method.owner, facts.constants)
            val cost = frameCost(locals.upperBound) + completed.maxOf { chunk -> chunk.frameCost } + slotFrameCost
            context.lowerDispatcher(methods, dispatchTable(chunks), cost, dynamic, resetsSlots)
            context.finishLocals()
            context.emit.removeDeadStores(locals.firstLocalAfterParameters)
            val dispatcherBytes = codeLength(dispatcher, close(dispatcher))
            if (dispatcherBytes > MAX_SHORT_BRANCH_METHOD_BYTES || sizeCounter.exact(dispatcher, dispatcherBytes) > limits.dispatcher) {
                return DispatcherResult.Rejected("function needs ${completed.size} chunks, more than one dispatcher of ${sizeCounter.describe(limits.dispatcher)} holds")
            }
            val keptChunks = if (detachedGroupClasses == DetachedGroupClasses.StagedPerGroup) chunks.chunks.filter { chunk -> chunk.method.owner == method.owner } else chunks.chunks
            kept = keptChunks.map { chunk -> chunkMethods.getValue(chunk.ordinal) } +
                GeneratedMethod(null, dispatcher, null, context.boundFields.values, context.longsFields.values)
            keptStaged = staged
            DispatcherResult.Emitted(method)
        }
    }

    private inline fun <T> rejecting(
        rejected: (String) -> T,
        block: () -> T,
    ): T {
        return try {
            block()
        } catch (unsupported: Unsupported) {
            rejected(unsupported.message ?: UNSUPPORTED)
        } catch (unsupported: UnsupportedShape) {
            rejected(unsupported.message ?: UNSUPPORTED)
        }
    }

    private fun continuationIds(continuations: ContinuationIds): IntArray {
        return IntArray(function.instructions.size + 1) { position -> continuations.id(position) }
    }

    private fun memoryMode(
        positions: IntRange,
    ): MemoryMode {

        val reads = table.accesses.usesMemory(positions.first, positions.last + 1, 0)

        return if (reads) functionMemory else MemoryMode.Helper
    }

    private fun chunk(
        planned: PlannedChunk,
        continuations: ContinuationIds,
        constants: FunctionConstants,
    ): ChunkAttempt {
        val chunkFrame = planned.frame
        val range = planned.start until planned.end
        val memoryMode = memoryMode(range)
        val slots = chunkFrame.held.indices.filter { slot -> chunkFrame.held[slot].toInt() != 0 }.toIntArray()
        val locals = localAssigner.assign(CHUNK_ARGUMENTS, slots, memoryMode, facts.lanes.valueWords)
        val node = methodNode(CHUNK_PLACEHOLDER, chunkDescriptor(module.bindingType))
        val chunk = Chunk(planned.start, planned.end, planned.entries, continuations, resetsSlots, chunkFrame.reloads, chunkFrame.spills, chunkFrame.protects)
        val context = LowerContext(facts, slotKinds, locals, Emitter(node), planned.method.owner, constants, chunk)
        context.lowerChunkBody()
        if (locals.size > limits.homes) return ChunkAttempt(null, 0)
        context.finishLocals()
        context.emit.removeDeadStores(locals.firstLocalAfterParameters)
        val end = close(node)
        val length = settled(node, end, context.emittedSize, limits.chunk)
        val lowered = if (length <= limits.chunk) {
            LoweredChunk(
                node = node,
                exits = (chunk.exits.keys + chunk.dynamicExits).toIntArray(),
                dynamicExits = chunk.dynamicExits.toIntArray(),
                frameCost = frameCost(locals.size),
                boundFields = context.boundFields.values,
                longsFields = context.longsFields.values,
            )
        } else {
            null
        }
        return ChunkAttempt(lowered, length)
    }

    private fun methodNode(
        name: String,
        descriptor: String,
    ) =
        MethodNode(Opcodes.ASM9, Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, name, descriptor, null, null).apply { visitCode() }

    private fun close(
        node: MethodNode,
    ): Label {
        node.tryCatchBlocks.removeAll { block -> !protectsCode(block) }
        val end = Label()
        node.visitLabel(end)
        node.visitMaxs(0, 0)
        node.visitEnd()
        return end
    }

    private fun settled(
        node: MethodNode,
        end: Label,
        counted: Int,
        limit: Int,
    ): Int {

        if (counted <= limit || counted > limit + limits.exactBand) {
            return counted
        }

        return sizeCounter.exact(node, codeLength(node, end))
    }

    private inner class ClassEmittedMethod(
        private val generated: GeneratedMethod,
        override val sizes: MethodSizes,
    ) : EmittedMethod {

        override fun keep(): MethodRef {
            kept = listOf(generated)
            return method
        }

        override fun discard() {
        }
    }

    private companion object {
        const val UNSUPPORTED = "unsupported"
    }
}

private fun dispatchTable(chunks: ChunkPlan): LongArray {

    val table = LongArray(chunks.continuations.count) { -1L }
    for (chunk in chunks.chunks) {
        chunk.entries.forEachIndexed { local, entry ->
            table[chunks.continuations.id(entry)] = (chunk.ordinal.toLong() shl ENTRY_BITS) or local.toLong()
        }
    }

    return table
}

private fun protectsCode(
    block: TryCatchBlockNode,
): Boolean {
    var instruction = block.start.next
    while (instruction != null && instruction !== block.end) {
        if (instruction.opcode >= 0) {
            return true
        }
        instruction = instruction.next
    }
    return false
}

private fun codeLength(
    node: MethodNode,
    end: Label,
): Int {
    val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
    writer.visit(CLASS_FILE_VERSION, Opcodes.ACC_PUBLIC, "Probe", null, "java/lang/Object", null)
    CONSTANT_POOL_PADDING.forEach(writer::newConst)
    node.accept(writer)
    return (end.info as LabelNode).label.offset
}

private const val SINGLE_BYTE_CONSTANT_INDICES = 256

private val CONSTANT_POOL_PADDING = Array(SINGLE_BYTE_CONSTANT_INDICES) { index -> "$index" }

private class LoweredChunk(
    val node: MethodNode,
    val exits: IntArray,
    val dynamicExits: IntArray,
    val frameCost: Int,
    val boundFields: Collection<BoundField>,
    val longsFields: Collection<LongsField>,
)

private class ChunkAttempt(
    val chunk: LoweredChunk?,
    val length: Int,
)

private const val CHUNK_PLACEHOLDER = "chunk"
