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
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES
import io.github.charlietap.chasm.compiler.backend.jvm.abi.chunkClassDescriptor
import io.github.charlietap.chasm.compiler.backend.jvm.abi.functionName
import io.github.charlietap.chasm.compiler.backend.jvm.binding.ClassConstants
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
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPaths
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
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.ClassFragment
import io.github.charlietap.klaas.CodeEmitter
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.KlaasBranchTooFarException
import io.github.charlietap.klaas.KlaasClassFullException
import io.github.charlietap.klaas.KlaasMethodTooLargeException

internal fun interface FunctionLowerer {
    fun lower(
        module: ClassModuleContext,
        worker: ClassWorkerState,
        klass: ClassBuilder,
        planner: FunctionPlanner,
        function: CirFunction,
        method: MethodRef,
    ): FunctionResult
}

internal class GeneratedMethod<out C : MethodCode>(
    val code: C,
    val chunk: ChunkShape?,
    val boundFields: Collection<BoundField>,
    val longsFields: Collection<LongsField>,
)

internal sealed interface MethodCode {

    class InBatchClass : MethodCode

    sealed interface InFragment : MethodCode {
        val fragment: ClassFragment
    }

    class Attached(
        override val fragment: ClassFragment,
    ) : InFragment

    class Detached(
        override val fragment: ClassFragment,
        val owner: String,
    ) : InFragment
}

internal class ChunkShape(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    val exits: IntArray,
    val continuations: ContinuationIds,
)

internal sealed interface FunctionResult {

    class Lowered(
        val methods: List<GeneratedMethod<MethodCode>>,
        val outcome: FunctionOutcome.Emitted,
        val staged: List<StagedCode<Nothing>>,
        val ownedClasses: List<StagedClass>,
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
        worker: ClassWorkerState,
        klass: ClassBuilder,
        planner: FunctionPlanner,
        function: CirFunction,
        method: MethodRef,
    ): FunctionResult {

        val limits = module.profile.limits
        val forced = module.options.splitInstructions
        val detachedGroupClasses = if (helpers.buildsOnOtherWorkers) DetachedGroupClasses.StagedPerGroup else DetachedGroupClasses.WrittenWithOwner
        val emitter = ClassFunctionEmitter(worker, klass, method, limits, detachedGroupClasses)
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
            recordsSites = module.options.stacktraces,
        )

        return when (val outcome = shaper.shape(function)) {
            is FunctionOutcome.Rejected -> FunctionResult.Rejected(outcome.reason)
            is FunctionOutcome.Emitted -> FunctionResult.Lowered(emitter.generated(), outcome, emitter.staged(), emitter.ownedClasses())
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
    private val worker: ClassWorkerState,
    private val batch: ClassBuilder,
    private val method: MethodRef,
    private val limits: MethodLimits,
    private val detachedGroupClasses: DetachedGroupClasses,
) : FunctionEmitter<Nothing> {

    private var emission: FunctionEmission? = null

    fun generated(): List<GeneratedMethod<MethodCode>> {
        return checkNotNull(emission).generated()
    }

    fun staged(): List<StagedCode<Nothing>> {
        return checkNotNull(emission).staged()
    }

    fun ownedClasses(): List<StagedClass> {
        return checkNotNull(emission).ownedClasses()
    }

    override fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt {
        return emission(plan).whole(batch, memory)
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
        return emission(plan).dispatcher(batch, chunks, completed, staged)
    }

    private fun emission(plan: FunctionPlan): FunctionEmission {

        val current = emission
        if (current != null && current.plan === plan) {
            return current
        }

        return FunctionEmission(worker, plan, method, limits, detachedGroupClasses).also { created -> emission = created }
    }
}

internal class FunctionEmission(
    private val worker: ClassWorkerState,
    val plan: FunctionPlan,
    private val method: MethodRef,
    private val limits: MethodLimits,
    private val detachedGroupClasses: DetachedGroupClasses,
) {

    private val module = worker.context

    private val symbols = worker.symbols

    private val function = plan.function

    private val frame = plan.frame

    private val table = plan.table

    private val parameterCount = frame.type.params.types.size

    private val slotKindFlow = plan.kinds(FrameEntry.Restored)

    private val sizeCounter = module.options.sizeCounter

    private val facts = FunctionFacts(module, plan, method.owner)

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

    private val chunkMethods = HashMap<Int, GeneratedMethod<MethodCode.InFragment>>()

    private var kept: List<GeneratedMethod<MethodCode>> = emptyList()

    private var keptStaged: List<StagedCode<Nothing>> = emptyList()

    private var owned: List<StagedClass> = emptyList()

    fun generated(): List<GeneratedMethod<MethodCode>> {
        return kept
    }

    fun staged(): List<StagedCode<Nothing>> {
        return keptStaged
    }

    fun ownedClasses(): List<StagedClass> {
        return owned
    }

    fun whole(
        batch: ClassBuilder,
        memory: MemoryMode,
    ): WholeAttempt {
        return rejecting(WholeAttempt::Rejected) {
            wholeInto(MemberSink.InClass(batch), memory) {
                wholeInto(MemberSink.InFragment(batch, worker), memory) { measured -> measured }
            }
        }
    }

    private fun wholeInto(
        sink: MemberSink,
        memory: MemoryMode,
        poolFull: (WholeAttempt.Aborted) -> WholeAttempt,
    ): WholeAttempt {

        val locals = localAssigner.assign(method.parameters.drop(3), IntArray(frame.frameSlots) { slot -> slot }, memory, facts.lanes.valueWords)
        val positionSizes = IntArray(function.instructions.size + 1)
        val code = try {
            sink.begin(symbols.method(method))
        } catch (full: KlaasClassFullException) {
            return poolFull(measuredUntil(LowerContext.PROLOGUE, positionSizes))
        }
        val siteRecorder = if (module.options.stacktraces) SiteRecorder() else null
        val emit = Emitter(code, symbols, code.locals(), worker.storeCandidates, siteRecorder)
        val context = LowerContext(facts, slotKinds, locals, emit, method.owner, facts.constants, positionSizes = positionSizes)
        val assembly = try {
            val scratchMark = context.lowerFunctionBody(frameCost(locals.upperBound))
            if (locals.size > limits.homes) {
                sink.abandon(code)
                return WholeAttempt.Refused(Refusal.Homes)
            }
            context.finishLocals(scratchMark)
            assemble(code)
        } catch (full: KlaasClassFullException) {
            sink.abandon(code)
            return poolFull(measuredUntil(context.position, positionSizes))
        } catch (failure: Exception) {
            sink.abandon(code)
            throw failure
        }

        return when (assembly) {
            is Assembly.Assembled -> {
                val sizes = MethodSizes(sizeCounter.total(assembly.bytes, emit.dexUnits), positionSizes, inlineAccess = 0)
                val generated = GeneratedMethod(MethodCode.InBatchClass(), null, context.boundFields.values, context.longsFields.values)
                val sites = siteRecorder?.sites() ?: MethodSites.EMPTY
                WholeAttempt.Emitted(ClassEmittedMethod(generated, sink, code, sizes, sites))
            }
            is Assembly.Refused -> {
                sink.abandon(code)
                val sizes = MethodSizes(sizeCounter.total(assembly.settledBytes, emit.dexUnits), positionSizes, inlineAccess = 0)
                WholeAttempt.Aborted(sizes, function.instructions.size)
            }
        }
    }

    private fun measuredUntil(
        position: Int,
        positionSizes: IntArray,
    ): WholeAttempt.Aborted {

        val measured = maxOf(position, 0)

        return WholeAttempt.Aborted(MethodSizes(positionSizes[measured], positionSizes, inlineAccess = 0), measured)
    }

    fun chunks(
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<Nothing> {
        return rejecting<ChunkResult<Nothing>>({ reason -> ChunkResult.Rejected(reason) }) {
            val completed = ArrayList<CompletedChunk>()
            val cuts = ArrayList<CutRequest>()
            val stagedPerGroup = detachedGroupClasses == DetachedGroupClasses.StagedPerGroup && group.detached
            val groupMethods = ArrayList<GeneratedMethod<MethodCode.InFragment>>(group.chunks.size)
            val constants = if (group.detached) FunctionConstants(functionName(function.index.index), group.owner) else facts.constants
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
                val code = if (group.detached) MethodCode.Detached(lowered.fragment, group.owner) else MethodCode.Attached(lowered.fragment)
                val shape = if (stagedPerGroup) null else ChunkShape(planned.start, planned.end, planned.entries, lowered.exits, chunks.continuations)
                val generated = GeneratedMethod(code, shape, lowered.boundFields, lowered.longsFields)
                if (!stagedPerGroup) {
                    chunkMethods[planned.ordinal] = generated
                }
                groupMethods += generated
                completed += CompletedChunk(planned.ordinal, planned.method, lowered.frameCost, lowered.sites, lowered.dynamicExits)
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
        methods: List<GeneratedMethod<MethodCode.InFragment>>,
    ): ChunkResult<Nothing> {

        val groupFacts = EmissionFacts(module.plan.binding.fieldCount)
        methods.forEach { generated -> generated.boundFields.forEach(groupFacts::use) }

        val owner = internalName(group.owner)
        val bytes = detachedClass(group.owner, methods)
        val code = StagedCode<Nothing>(generated = listOf(owner), classes = listOf(StagedClass(owner, bytes)))

        return ChunkResult.Emitted(group, completed, cuts = emptyList(), code = code, facts = groupFacts)
    }

    private fun detachedClass(
        owner: String,
        methods: List<GeneratedMethod<MethodCode.InFragment>>,
    ): ByteArray {

        val klass = worker.beginChunksClass(owner)
        for (generated in methods) {
            klass.add(generated.code.fragment)
        }
        ClassConstants(owner, methods.flatMap { generated -> generated.longsFields }.distinctBy(LongsField::name)).declare(klass, symbols)

        return worker.finishChunksClass()
    }

    fun dispatcher(
        batch: ClassBuilder,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<Nothing>>,
    ): DispatcherResult {
        return rejecting(DispatcherResult::Rejected) {
            dispatcherInto(batch, MemberSink.InClass(batch), chunks, completed, staged) {
                dispatcherInto(batch, MemberSink.InFragment(batch, worker), chunks, completed, staged) { full ->
                    DispatcherResult.Rejected(classFullMessage(method.owner, full))
                }
            }
        }
    }

    private fun dispatcherInto(
        batch: ClassBuilder,
        sink: MemberSink,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<Nothing>>,
        poolFull: (KlaasClassFullException) -> DispatcherResult,
    ): DispatcherResult {

        val continuations = chunks.continuations
        val methods = completed.map { chunk -> ChunkMethod(chunk.method.name, chunk.method.owner) }
        val dynamic = completed.flatMap { chunk -> chunk.dynamicExits.asList() }.distinct()
            .associateWith { position -> continuations.id(position) }
        val locals = localAssigner.assign(method.parameters.drop(3), IntArray(0), MemoryMode.Helper, callLaneWords = 0)
        val slotFrameCost = (frame.frameSlots * 8 + 31) / 32
        val code = try {
            sink.begin(symbols.method(method))
        } catch (full: KlaasClassFullException) {
            return poolFull(full)
        }
        val emit = Emitter(code, symbols, code.locals(), worker.storeCandidates)
        val context = LowerContext(facts, slotKinds, locals, emit, method.owner, facts.constants)
        val assembly = try {
            val cost = frameCost(locals.upperBound) + completed.maxOf { chunk -> chunk.frameCost } + slotFrameCost
            val scratchMark = context.lowerDispatcher(methods, dispatchTable(chunks), cost, dynamic, resetsSlots)
            context.finishLocals(scratchMark)
            assemble(code)
        } catch (full: KlaasClassFullException) {
            sink.abandon(code)
            return poolFull(full)
        } catch (failure: Exception) {
            sink.abandon(code)
            throw failure
        }
        val fits = assembly is Assembly.Assembled &&
            assembly.bytes <= MAX_SHORT_BRANCH_METHOD_BYTES &&
            sizeCounter.total(assembly.bytes, emit.dexUnits) <= limits.dispatcher
        if (!fits) {
            sink.abandon(code)
            return DispatcherResult.Rejected("function needs ${completed.size} chunks, more than one dispatcher of ${sizeCounter.describe(limits.dispatcher)} holds")
        }
        sink.keep(code)

        val keptChunks = if (detachedGroupClasses == DetachedGroupClasses.StagedPerGroup) chunks.chunks.filter { chunk -> chunk.method.owner == method.owner } else chunks.chunks
        val keptMethods = keptChunks.map { chunk -> chunkMethods.getValue(chunk.ordinal) }
        val detached = LinkedHashMap<String, MutableList<GeneratedMethod<MethodCode.InFragment>>>()
        for (generated in keptMethods) {
            when (val chunkCode = generated.code) {
                is MethodCode.Attached -> batch.add(chunkCode.fragment)
                is MethodCode.Detached -> detached.getOrPut(chunkCode.owner) { ArrayList() } += generated
            }
        }
        owned = detached.map { (owner, ownerMethods) -> StagedClass(internalName(owner), detachedClass(owner, ownerMethods)) }
        kept = keptMethods + GeneratedMethod(MethodCode.InBatchClass(), null, context.boundFields.values, context.longsFields.values)
        keptStaged = staged

        return DispatcherResult.Emitted(method)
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

    private fun chunk(
        planned: PlannedChunk,
        continuations: ContinuationIds,
        constants: FunctionConstants,
    ): ChunkAttempt {

        var refused = ChunkAttempt(null, 0)
        for (paths in planned.frame.paths) {
            val attempt = chunk(planned, paths, continuations, constants)
            if (attempt.chunk != null) {
                return attempt
            }
            refused = attempt
        }

        return refused
    }

    private fun chunk(
        planned: PlannedChunk,
        paths: ChunkPaths,
        continuations: ContinuationIds,
        constants: FunctionConstants,
    ): ChunkAttempt {
        val chunkFrame = planned.frame
        val memoryMode = if (chunkFrame.usesMemory) functionMemory else MemoryMode.Helper
        val slots = chunkFrame.held.indices.filter { slot -> chunkFrame.held[slot].toInt() != 0 }.toIntArray()
        val locals = localAssigner.assign(CHUNK_ARGUMENTS, slots, memoryMode, facts.lanes.valueWords)
        val members = worker.beginChunksFragment()
        try {
            val code = members.beginStaticMethod(symbols.method(planned.method), maxCodeBytes = UNLIMITED_CODE_BYTES)
            val siteRecorder = if (module.options.stacktraces) SiteRecorder() else null
            val emit = Emitter(code, symbols, code.locals(), worker.storeCandidates, siteRecorder)
            val chunk = Chunk(planned.start, planned.end, planned.entries, continuations, resetsSlots, emit, paths, chunkFrame.protects)
            val context = LowerContext(facts, slotKinds, locals, emit, planned.method.owner, constants, chunk)
            val scratchMark = context.lowerChunkBody()
            if (locals.size > limits.homes) {
                worker.abortChunksFragment()
                return ChunkAttempt(null, 0)
            }
            context.finishLocals(scratchMark)
            val length = when (val assembly = assemble(code)) {
                is Assembly.Assembled -> sizeCounter.total(assembly.bytes, emit.dexUnits)
                is Assembly.Refused -> maxOf(sizeCounter.total(assembly.settledBytes, emit.dexUnits), limits.chunk + 1)
            }
            if (length > limits.chunk) {
                worker.abortChunksFragment()
                return ChunkAttempt(null, length)
            }
            code.finish()
            val lowered = LoweredChunk(
                fragment = worker.detachChunksFragment(),
                exits = (chunk.exits.keys + chunk.dynamicExits).toIntArray(),
                dynamicExits = chunk.dynamicExits.toIntArray(),
                frameCost = frameCost(locals.size),
                sites = siteRecorder?.sites() ?: MethodSites.EMPTY,
                boundFields = context.boundFields.values,
                longsFields = context.longsFields.values,
            )
            return ChunkAttempt(lowered, length)
        } catch (full: KlaasClassFullException) {
            worker.abortChunksFragment()
            return ChunkAttempt(null, limits.chunk + 1)
        } catch (failure: Exception) {
            worker.abortChunksFragment()
            throw failure
        }
    }

    private fun assemble(code: CodeEmitter): Assembly {
        val written = code.codeBytes
        return try {
            code.assemble()
            Assembly.Assembled(code.codeBytes)
        } catch (tooLarge: KlaasMethodTooLargeException) {
            Assembly.Refused(tooLarge.settledCodeBytes ?: written)
        } catch (tooFar: KlaasBranchTooFarException) {
            Assembly.Refused(tooFar.settledCodeBytes)
        }
    }

    private inner class ClassEmittedMethod(
        private val generated: GeneratedMethod<MethodCode.InBatchClass>,
        private val sink: MemberSink,
        private val code: CodeEmitter,
        override val sizes: MethodSizes,
        override val sites: MethodSites,
    ) : EmittedMethod {

        override fun keep(): MethodRef {
            sink.keep(code)
            kept = listOf(generated)
            return method
        }

        override fun discard() {
            sink.abandon(code)
        }
    }

    private companion object {
        const val UNSUPPORTED = "unsupported"
    }
}

private sealed interface MemberSink {

    fun begin(method: JvmMethod): CodeEmitter

    fun keep(code: CodeEmitter)

    fun abandon(code: CodeEmitter)

    class InClass(
        private val klass: ClassBuilder,
    ) : MemberSink {

        override fun begin(method: JvmMethod): CodeEmitter {
            return klass.beginStaticMethod(method, maxCodeBytes = UNLIMITED_CODE_BYTES)
        }

        override fun keep(code: CodeEmitter) {
            code.finish()
        }

        override fun abandon(code: CodeEmitter) {
            code.abort()
        }
    }

    class InFragment(
        private val klass: ClassBuilder,
        private val worker: ClassWorkerState,
    ) : MemberSink {

        private val fragment = worker.beginChunksFragment()

        override fun begin(method: JvmMethod): CodeEmitter {
            return try {
                fragment.beginStaticMethod(method, maxCodeBytes = UNLIMITED_CODE_BYTES)
            } catch (full: KlaasClassFullException) {
                worker.abortChunksFragment()
                throw full
            }
        }

        override fun keep(code: CodeEmitter) {
            code.finish()
            klass.add(worker.detachChunksFragment())
        }

        override fun abandon(code: CodeEmitter) {
            code.abort()
            worker.abortChunksFragment()
        }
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

private sealed interface Assembly {

    class Assembled(
        val bytes: Int,
    ) : Assembly

    class Refused(
        val settledBytes: Int,
    ) : Assembly
}

private class LoweredChunk(
    val fragment: ClassFragment,
    val exits: IntArray,
    val dynamicExits: IntArray,
    val frameCost: Int,
    val sites: MethodSites,
    val boundFields: Collection<BoundField>,
    val longsFields: Collection<LongsField>,
)

private class ChunkAttempt(
    val chunk: LoweredChunk?,
    val length: Int,
)

private const val UNLIMITED_CODE_BYTES = Int.MAX_VALUE
