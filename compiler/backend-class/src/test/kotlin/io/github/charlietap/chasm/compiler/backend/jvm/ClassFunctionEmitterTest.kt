package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFramePlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlanner
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.CompletedChunk
import io.github.charlietap.chasm.compiler.backend.shape.PlannedChunk
import io.github.charlietap.chasm.compiler.backend.shape.ShapeEvent
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.WholeAttempt
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.runtime.compiled.CHUNK_METHOD_SEPARATOR
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClassFunctionEmitterTest {

    @Test
    fun `a function within the method limit is kept whole`() {

        val ledger = RecordingLedger()

        val result = assertIs<FunctionResult.Lowered>(lower(LATE_OVERFLOW, JvmOptions(), ledger).result)

        assertEquals(1, result.methods.size)
        assertEquals(listOf(ShapeEvent.KeptWhole), ledger.events)
    }

    @Test
    fun `a function over the method limit is split on its measured sizes and every chunk enters by local entry number`() {

        val ledger = RecordingLedger()

        val lowering = lower(LATE_OVERFLOW, JvmOptions(sizeCounter = BytecodeSizeCounter(SMALL_METHOD)), ledger)
        val result = assertIs<FunctionResult.Lowered>(lowering.result)

        val chunks = result.methods.mapNotNull { generated -> generated.chunk }
        assertTrue(chunks.size > 1)
        assertEquals(listOf(ShapeEvent.CompletedOverLimit, ShapeEvent.Split), ledger.events.take(2))
        chunks.forEachIndexed { ordinal, chunk ->
            assertEquals(chunk.start, chunk.entries.first())
            val node = lowering.methods.getValue(result.outcome.methods[ordinal + 1].name)
            val switch = node.instructions.first { instruction -> instruction is TableSwitchInsnNode } as TableSwitchInsnNode
            assertEquals(0, switch.min)
            assertEquals(chunk.entries.size, switch.labels.size)
        }
    }

    @Test
    fun `a chunk cut again after its siblings were emitted keeps every other chunk and names the new part by the next ordinal`() {

        val ledger = RecordingLedger()
        val options = JvmOptions(splitInstructions = LATE_SPLIT, overflowingChunks = setOf(LATE_OVERFLOWING_CHUNK))

        val lowering = lower(LATE_OVERFLOW, options, ledger)
        val result = assertIs<FunctionResult.Lowered>(lowering.result)

        val chunks = result.outcome.methods.drop(1).map { method -> method.name }.zip(result.methods.mapNotNull { generated -> generated.chunk?.start })
        assertTrue(chunks.all { (name, _) -> name in lowering.methods })
        assertEquals(LATE_STARTS.indices.map { ordinal -> "f0\$c$ordinal" to LATE_STARTS[ordinal] }, chunks)
        assertEquals(1, ledger.events.count { event -> event == ShapeEvent.ChunkCutAgain })
    }

    @Test
    fun `a dispatcher over its limit rejects the function with its chunk count`() {

        val options = JvmOptions(splitInstructions = 1, sizeCounter = SmallDispatcher(BytecodeSizeCounter()))

        val result = assertIs<FunctionResult.Rejected>(lower(LATE_OVERFLOW, options, RecordingLedger()).result)

        assertTrue(result.reason.startsWith("function needs "), result.reason)
    }

    @Test
    fun `a chunk refused for its size leaves the worker able to lower the next`() {

        val setup = Setup(fixture(LATE_OVERFLOW), JvmOptions(splitInstructions = LATE_SPLIT, sizeCounter = FirstOversized(BytecodeSizeCounter(), attempts = 2)))
        val worker = ClassWorkerState(setup.lowering)
        val emitter = ClassFunctionEmitter(worker, worker.beginMethodsClass(setup.method.owner), setup.method, setup.limits, DetachedGroupClasses.WrittenWithOwner)
        val plan = setup.plan()
        val chunks = setup.chunkPlanner(LATE_SPLIT).plan(plan, MethodSizes(0, IntArray(setup.function.instructions.size + 1), inlineAccess = 0))
        val group = chunks.pending.single()

        val result = assertIs<ChunkResult.Emitted<Nothing>>(emitter.chunks(plan, chunks, group))

        assertEquals(listOf(group.chunks.first().ordinal), result.cuts.map { cut -> cut.chunk.ordinal })
        assertEquals(setup.limits.chunk + 1, result.cuts.single().measured)
        assertEquals(group.chunks.drop(1).map(PlannedChunk::ordinal), result.completed.map(CompletedChunk::ordinal))
        worker.beginChunksFragment().abort()
    }

    @Test
    fun `a chunk too large with separate paths is lowered with shared ones instead of being cut`() {

        val setup = Setup(fixture(LATE_OVERFLOW), JvmOptions(splitInstructions = LATE_SPLIT, sizeCounter = FirstOversized(BytecodeSizeCounter(), attempts = 1)))
        val worker = ClassWorkerState(setup.lowering)
        val emitter = ClassFunctionEmitter(worker, worker.beginMethodsClass(setup.method.owner), setup.method, setup.limits, DetachedGroupClasses.WrittenWithOwner)
        val plan = setup.plan()
        val chunks = setup.chunkPlanner(LATE_SPLIT).plan(plan, MethodSizes(0, IntArray(setup.function.instructions.size + 1), inlineAccess = 0))
        val group = chunks.pending.single()

        val result = assertIs<ChunkResult.Emitted<Nothing>>(emitter.chunks(plan, chunks, group))

        assertEquals(emptyList(), result.cuts)
        assertEquals(group.chunks.map(PlannedChunk::ordinal), result.completed.map(CompletedChunk::ordinal))
        worker.beginChunksFragment().abort()
    }

    @Test
    fun `whole method discarded leaves the batch class as before`() {

        val setup = Setup(fixture(LATE_OVERFLOW), JvmOptions())
        val worker = ClassWorkerState(setup.lowering)
        val emitter = ClassFunctionEmitter(worker, worker.beginMethodsClass(setup.method.owner), setup.method, setup.limits, DetachedGroupClasses.WrittenWithOwner)
        val plan = setup.plan()

        assertIs<WholeAttempt.Emitted>(emitter.whole(plan, plan.memory)).method.discard()

        val untouched = ClassWorkerState(setup.lowering).run {
            beginMethodsClass(setup.method.owner)
            finishMethodsClass()
        }
        assertContentEquals(untouched, worker.finishMethodsClass())
        worker.beginChunksFragment().abort()
    }

    @Test
    fun `chunks replaced in a later round do not reach the class`() {

        val ledger = RecordingLedger()
        val options = JvmOptions(splitInstructions = DETACHED_SPLIT, overflowingChunks = setOf(DETACHED_OVERFLOWING_CHUNK))

        val lowering = lower(longFunctionModule(DETACHED_STEPS), options, ledger)
        val result = assertIs<FunctionResult.Lowered>(lowering.result)

        assertTrue(result.ownedClasses.size > 1)
        assertTrue(ShapeEvent.ChunkCutAgain in ledger.events)
        lowering.classes.forEach { node ->
            val names = node.methods.map { method -> method.name }
            assertEquals(names.distinct(), names, node.name)
        }
        val chunkMethods = lowering.classes.flatMap { node -> node.methods }.map { method -> method.name }.filter { name -> CHUNK_METHOD_SEPARATOR in name }
        assertEquals(result.outcome.methods.drop(1).map(MethodRef::name).sorted(), chunkMethods.sorted())
    }

    private fun lower(
        name: String,
        options: JvmOptions,
        ledger: ShapeLedger,
    ): Lowering {
        return lower(fixture(name), options, ledger)
    }

    private fun lower(
        bytes: ByteArray,
        options: JvmOptions,
        ledger: ShapeLedger,
    ): Lowering {

        val setup = Setup(bytes, options)
        val worker = ClassWorkerState(setup.lowering)
        val klass = worker.beginMethodsClass(setup.method.owner)
        val result = ShapingFunctionLowerer(ledger = ledger).lower(setup.lowering, worker, klass, setup.lowering.functionPlanner(FunctionWorkspace()), setup.function, setup.method)
        val owned = (result as? FunctionResult.Lowered)?.ownedClasses.orEmpty().map(StagedClass::bytes)
        val classes = (owned + worker.finishMethodsClass()).map { written ->
            ClassNode().also { node -> ClassReader(written).accept(node, 0) }
        }

        return Lowering(result, classes)
    }

    private class Setup(
        bytes: ByteArray,
        options: JvmOptions,
    ) {

        private val module = decodeModule(bytes)

        private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

        val lowering = classModuleContext(module, code, ModuleDeclarationsFactory(module), options, availableParallelProcessors())

        val function = code.functions.first()

        val method = lowering.functionMethod(function.index)

        val limits = lowering.profile.limits

        fun plan(): FunctionPlan {
            return lowering.functionPlanner(FunctionWorkspace()).plan(function)
        }

        fun chunkPlanner(forced: Int): ChunkPlanner {
            return ChunkPlanner(limits, ClassChunkNames(lowering, method), ChunkFramePlanner(limits, FunctionSummarizer(lowering.declarations, lowering.referenceTests)), forced)
        }
    }

    private class Lowering(
        val result: FunctionResult,
        val classes: List<ClassNode>,
    ) {

        val methods: Map<String, MethodNode> = classes.flatMap { node -> node.methods }.associateBy { node -> node.name }
    }

    private class FirstOversized(
        private val delegate: SizeCounter,
        private val attempts: Int,
    ) : SizeCounter by delegate {

        private var measured = 0

        override fun total(
            bytes: Int,
            dexUnits: Int,
        ): Int {
            if (measured == attempts) {
                return delegate.total(bytes, dexUnits)
            }
            measured++
            return delegate.limit + 1
        }
    }

    private class SmallDispatcher(
        private val delegate: SizeCounter,
    ) : SizeCounter by delegate {

        override val dispatcherLimit: Int = TINY_DISPATCHER
    }

    private class RecordingLedger : ShapeLedger {

        val events = ArrayList<ShapeEvent>()

        override fun record(
            function: FunctionIndex,
            event: ShapeEvent,
            size: Int,
        ) {
            events += event
        }
    }

    private companion object {
        const val LATE_OVERFLOW = "late_overflow"
        const val SMALL_METHOD = 200
        const val LATE_SPLIT = 8
        const val LATE_OVERFLOWING_CHUNK = 2
        const val TINY_DISPATCHER = 20
        const val DETACHED_STEPS = 12_000
        const val DETACHED_SPLIT = 2_000
        const val DETACHED_OVERFLOWING_CHUNK = 1
        val LATE_STARTS = listOf(0, 8, 16, 24, 20)
    }
}
