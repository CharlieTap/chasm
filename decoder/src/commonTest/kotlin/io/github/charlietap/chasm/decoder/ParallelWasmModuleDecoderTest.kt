package io.github.charlietap.chasm.decoder

import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.layout.ModuleLayoutScanner
import io.github.charlietap.chasm.decoder.parallel.BodyWorker
import io.github.charlietap.chasm.decoder.parallel.ObserverState
import io.github.charlietap.chasm.decoder.parallel.ParallelDecoderContext
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalAtomicApi::class)
class ParallelWasmModuleDecoderTest {

    @Test
    fun `parallel decoding produces the serial module`() = runTest {
        val executor = TestParallelTaskExecutor()

        val serial = WasmModuleDecoder(ModuleConfig(), TWO_FUNCTION_MODULE)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_FUNCTION_MODULE,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
        )

        assertEquals(serial, parallel)
        assertEquals(2, executor.taskCount)
    }

    @Test
    fun `automatic decoding starts a worker for the sections and each batch at most`() = runTest {
        val module = nopModule(8_000, 40_000, 8_000, 40_000)
        val executor = TestParallelTaskExecutor()

        val serial = WasmModuleDecoder(ModuleConfig(), module)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = module,
            taskExecutor = executor,
            mode = DecodingMode.AUTO,
            availableProcessors = 8,
            policy = ParallelismPolicy(minimumWork = 64 * 1024L, workPerWorker = 16 * 1024L),
        )

        assertEquals(serial, parallel)
        assertEquals(3, executor.taskCount)
    }

    @Test
    fun `automatic decoding is serial when the batches are below the policy minimum`() = runTest {
        val module = nopModule(8_000, 280_000, 8_000, 280_000)
        val executor = TestParallelTaskExecutor()

        val serial = WasmModuleDecoder(ModuleConfig(), module)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = module,
            taskExecutor = executor,
            mode = DecodingMode.AUTO,
            availableProcessors = 8,
            policy = ParallelismPolicy(minimumWork = 560 * 1024L, workPerWorker = 64 * 1024L, minimumWorkers = 4),
        )

        assertEquals(serial, parallel)
        assertEquals(0, executor.taskCount)
    }

    @Test
    fun `invalid layout falls back to serial decoding`() = runTest {
        val executor = TestParallelTaskExecutor()
        val malformed = TWO_FUNCTION_MODULE.copyOf(TWO_FUNCTION_MODULE.size - 1)

        val serial = WasmModuleDecoder(ModuleConfig(), malformed)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
        )

        assertEquals(serial.toString(), parallel.toString())
        assertEquals(0, executor.taskCount)
    }

    @Test
    fun `body errors are independent of task completion order`() = runTest {
        val executor = TestParallelTaskExecutor(reverse = true)
        val malformed = TWO_FUNCTION_MODULE.copyOf().also { it[24] = 0xFF.toByte() }

        val serial = WasmModuleDecoder(ModuleConfig(), malformed)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
        )

        assertEquals(serial.toString(), parallel.toString())
        assertTrue(parallel.toString().contains("Err"))
    }

    @Test
    fun `a section out of order ahead of the code is reported ahead of a malformed body`() = runTest {
        val malformed = moduleOf(
            section(0x01, byteArrayOf(0x01, 0x60, 0x00, 0x00)),
            section(0x03, byteArrayOf(0x01, 0x00)),
            section(0x0B, byteArrayOf(0x00)),
            section(0x0A, byteArrayOf(0x01, 0x03, 0x00, 0xFF.toByte(), 0x0B)),
        )

        val serial = WasmModuleDecoder(ModuleConfig(), malformed)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = RecordingObserver(),
        )

        assertTrue(serial.toString().contains("ModuleMalformed"))
        assertEquals(serial.toString(), parallel.toString())
    }

    @Test
    fun `a malformed body is reported ahead of a malformed section after the code`() = runTest {
        val malformed = moduleOf(
            section(0x01, byteArrayOf(0x01, 0x60, 0x00, 0x00)),
            section(0x03, byteArrayOf(0x01, 0x00)),
            section(0x0A, byteArrayOf(0x01, 0x03, 0x00, 0xFF.toByte(), 0x0B)),
            section(0x0B, byteArrayOf(0x01, 0x7F)),
        )

        val serial = WasmModuleDecoder(ModuleConfig(), malformed)
        val parallel = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = RecordingObserver(),
        )
        val withoutTheBody = moduleOf(
            section(0x01, byteArrayOf(0x01, 0x60, 0x00, 0x00)),
            section(0x03, byteArrayOf(0x01, 0x00)),
            section(0x0A, byteArrayOf(0x01, 0x02, 0x00, 0x0B)),
            section(0x0B, byteArrayOf(0x01, 0x7F)),
        )

        assertTrue(serial.isErr)
        assertEquals(serial.toString(), parallel.toString())
        assertTrue(WasmModuleDecoder(ModuleConfig(), withoutTheBody).isErr)
        assertTrue(WasmModuleDecoder(ModuleConfig(), withoutTheBody).toString() != serial.toString())
    }

    @Test
    fun `an observer follows the module while it decodes`() = runTest {
        val executor = TestParallelTaskExecutor()
        val observer = RecordingObserver()

        val serial = WasmModuleDecoder(ModuleConfig(), TWO_NOP_FUNCTION_MODULE)
        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_NOP_FUNCTION_MODULE,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(serial, observed)
        assertEquals(2, executor.taskCount)
        assertEquals(listOf(2), observer.preludeFunctionCounts)
        assertEquals(listOf(0, 1), observer.observed.sorted())
        assertEquals(listOf(1, 1), observer.instructionCounts)
        assertEquals(1, observer.remainders)
    }

    @Test
    fun `a locating observer is given the offset of every instruction`() = runTest {
        val observer = LocatingObserver()

        ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_NOP_FUNCTION_MODULE,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        val expected = WasmFunctionBodyOffsets(ModuleConfig(), TWO_NOP_FUNCTION_MODULE)
        assertEquals(listOf(0, 1), observer.offsets.keys.sorted())
        assertEquals(expected.map { offsets -> offsets?.toList() }, listOf(observer.offsets[0]?.toList(), observer.offsets[1]?.toList()))
    }

    @Test
    fun `bodies decoded before a locating observer is ready keep their offsets`() = runTest {
        val executor = ConcurrentTaskExecutor()
        val observer = LocatingObserver(beforePrelude = { while (executor.completed.load() < 1) Unit })

        ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_NOP_FUNCTION_MODULE,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        val expected = WasmFunctionBodyOffsets(ModuleConfig(), TWO_NOP_FUNCTION_MODULE)
        assertEquals(expected.map { offsets -> offsets?.toList() }, listOf(observer.offsets[0]?.toList(), observer.offsets[1]?.toList()))
    }

    @Test
    fun `bodies decoded before the observer is ready are shown to it afterwards`() = runTest {
        val executor = ConcurrentTaskExecutor()
        // the worker decoding the sections is held in the prelude until the other has decoded every body
        val observer = RecordingObserver(beforePrelude = { while (executor.completed.load() < 1) Unit })

        val serial = WasmModuleDecoder(ModuleConfig(), TWO_NOP_FUNCTION_MODULE)
        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_NOP_FUNCTION_MODULE,
            taskExecutor = executor,
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(serial, observed)
        assertEquals(listOf(0, 1), observer.observed)
        assertEquals(listOf(1, 1), observer.instructionCounts)
        assertEquals(1, observer.remainders)
    }

    @Test
    fun `a single worker observes as one task of the executor`() = runTest {
        val executor = TestParallelTaskExecutor()
        val observer = RecordingObserver()

        val serial = WasmModuleDecoder(ModuleConfig(), TWO_FUNCTION_MODULE)
        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_FUNCTION_MODULE,
            taskExecutor = executor,
            mode = DecodingMode.AUTO,
            availableProcessors = 1,
            observer = observer,
        )

        assertEquals(serial, observed)
        assertEquals(1, executor.taskCount)
        assertEquals(listOf(0, 1), observer.observed)
        assertEquals(1, observer.remainders)
    }

    @Test
    fun `sections on either side of the code keep their order on every executor`() = runTest {
        val module = moduleOf(
            section(0x00, byteArrayOf(0x01, 0x61, 0x01)),
            section(0x01, byteArrayOf(0x01, 0x60, 0x00, 0x00)),
            section(0x03, byteArrayOf(0x02, 0x00, 0x00)),
            section(0x00, byteArrayOf(0x01, 0x62, 0x02)),
            section(0x0A, byteArrayOf(0x02, 0x02, 0x00, 0x0B, 0x02, 0x00, 0x0B)),
            section(0x00, byteArrayOf(0x01, 0x63, 0x03)),
            section(0x0B, byteArrayOf(0x01, 0x00, 0x41, 0x00, 0x0B, 0x01, 0x2A)),
            section(0x00, byteArrayOf(0x01, 0x64, 0x04)),
        )

        val serial = WasmModuleDecoder(ModuleConfig(), module)
        val executors = listOf(TestParallelTaskExecutor(), TestParallelTaskExecutor(reverse = true), ConcurrentTaskExecutor())
        val observers = executors.map { executor ->
            RecordingObserver().also { observer ->
                val parallel = ParallelWasmModuleDecoder(
                    config = ModuleConfig(),
                    bytes = module,
                    taskExecutor = executor,
                    mode = DecodingMode.PARALLEL,
                    availableProcessors = 4,
                    observer = observer,
                )
                assertEquals(serial, parallel)
            }
        }

        assertTrue(serial.isOk)
        assertEquals(List(executors.size) { listOf(1) }, observers.map(RecordingObserver::remainderDataSegments))
    }

    @Test
    fun `a module without code is observed once with all of its data`() = runTest {
        val module = moduleOf(
            section(0x05, byteArrayOf(0x01, 0x00, 0x01)),
            section(0x0B, byteArrayOf(0x02, 0x00, 0x41, 0x00, 0x0B, 0x01, 0x2A, 0x01, 0x01, 0x2B)),
            section(0x00, byteArrayOf(0x01, 0x61, 0x01)),
        )
        val observer = RecordingObserver()

        val serial = WasmModuleDecoder(ModuleConfig(), module)
        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = module,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.AUTO,
            availableProcessors = 4,
            observer = observer,
        )

        assertTrue(serial.isOk)
        assertEquals(serial, observed)
        assertEquals(listOf(0), observer.preludeFunctionCounts)
        assertEquals(listOf(2), observer.remainderDataSegments)
    }

    @Test
    fun `a malformed section after the code is reported when the sections ahead of it decode`() = runTest {
        val module = moduleOf(
            section(0x01, byteArrayOf(0x01, 0x60, 0x00, 0x00)),
            section(0x03, byteArrayOf(0x01, 0x00)),
            section(0x0A, byteArrayOf(0x01, 0x02, 0x00, 0x0B)),
            section(0x01, byteArrayOf(0x00)),
        )
        val observer = RecordingObserver()

        val serial = WasmModuleDecoder(ModuleConfig(), module)
        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = module,
            taskExecutor = TestParallelTaskExecutor(reverse = true),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertTrue(serial.isErr)
        assertEquals(serial.toString(), observed.toString())
        assertEquals(0, observer.remainders)
    }

    @Test
    fun `a cancelled single worker read stops at the next batch`() = runTest {
        val executor = CancellableTaskExecutor()
        val observer = RecordingObserver(onBody = { executor.cancelled = true })

        assertFailsWith<TestCancellation> {
            ParallelWasmModuleDecoder(
                config = ModuleConfig(),
                bytes = nopModule(9_000, 9_000, 9_000, 9_000),
                taskExecutor = executor,
                observer = observer,
                policy = ParallelismPolicy(minimumWork = Long.MAX_VALUE, workPerWorker = 1),
            )
        }
        assertEquals(listOf(0), observer.observed)
    }

    @Test
    fun `a worker shows the observer its earlier batches before its next one`() {
        val bytes = nopModule(9_000, 9_000, 9_000)
        val ranges = checkNotNull(ModuleLayoutScanner(bytes))
        val observer = RecordingObserver()
        val context = ParallelDecoderContext(ModuleConfig(), bytes, ranges, batchBodies(ranges), observer)
        val worker = BodyWorker(context, ParallelTaskScope {})

        worker.decode(0)
        worker.decode(1)
        val observedWhilePending = observer.observed.toList()
        context.observerState.store(ObserverState.FOLLOWING)
        worker.decode(2)

        assertEquals(emptyList(), observedWhilePending)
        assertEquals(listOf(0, 1, 2), observer.observed)
        assertEquals(emptyList(), worker.finish())
    }

    @Test
    fun `a worker that finishes after the observer is ready shows it every batch`() {
        val bytes = nopModule(9_000, 9_000, 9_000)
        val ranges = checkNotNull(ModuleLayoutScanner(bytes))
        val observer = RecordingObserver()
        val context = ParallelDecoderContext(ModuleConfig(), bytes, ranges, batchBodies(ranges), observer)
        val worker = BodyWorker(context, ParallelTaskScope {})

        worker.decode(0)
        worker.decode(1)
        context.observerState.store(ObserverState.FOLLOWING)

        assertEquals(emptyList(), worker.finish())
        assertEquals(listOf(0, 1), observer.observed)
    }

    @Test
    fun `a cancelled worker stops showing the observer its earlier batches`() {
        val bytes = nopModule(9_000, 9_000, 9_000)
        val ranges = checkNotNull(ModuleLayoutScanner(bytes))
        var cancelled = false
        val observer = RecordingObserver(onBody = { cancelled = true })
        val context = ParallelDecoderContext(ModuleConfig(), bytes, ranges, batchBodies(ranges), observer)
        val worker = BodyWorker(context, ParallelTaskScope { if (cancelled) throw TestCancellation() })

        worker.decode(0)
        worker.decode(1)
        context.observerState.store(ObserverState.FOLLOWING)

        assertFailsWith<TestCancellation> { worker.decode(2) }
        assertEquals(listOf(0), observer.observed)
    }

    @Test
    fun `a read never starts more workers than the executor runs at once`() = runTest {
        val executor = TestParallelTaskExecutor(parallelism = 2)
        val module = nopModule(9_000, 9_000, 9_000, 9_000, 9_000, 9_000)

        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = module,
            taskExecutor = executor,
            observer = RecordingObserver(),
            policy = ParallelismPolicy(minimumWork = 1, workPerWorker = 1),
        )

        assertEquals(WasmModuleDecoder(ModuleConfig(), module), observed)
        assertEquals(2, executor.taskCount)
    }

    @Test
    fun `bodies are not observed when the observer declines them`() = runTest {
        val observer = RecordingObserver(observeBodies = false)

        ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = TWO_FUNCTION_MODULE,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(emptyList(), observer.observed)
        assertEquals(0, observer.remainders)
    }

    @Test
    fun `a body that fails to decode is never observed`() = runTest {
        val observer = RecordingObserver()
        val malformed = TWO_FUNCTION_MODULE.copyOf().also { it[24] = 0xFF.toByte() }

        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(WasmModuleDecoder(ModuleConfig(), malformed).toString(), observed.toString())
        assertTrue(0 !in observer.observed)
    }

    @Test
    fun `an exception from the observer is thrown rather than returned as a decode error`() = runTest {
        val observer = RecordingObserver(onBody = { throw IllegalStateException() })

        assertFailsWith<IllegalStateException> {
            ParallelWasmModuleDecoder(
                config = ModuleConfig(),
                bytes = TWO_FUNCTION_MODULE,
                taskExecutor = TestParallelTaskExecutor(),
                mode = DecodingMode.PARALLEL,
                availableProcessors = 4,
                observer = observer,
            )
        }
    }

    @Test
    fun `an unreadable layout is decoded without the observer`() = runTest {
        val observer = RecordingObserver()
        val malformed = TWO_FUNCTION_MODULE.copyOf(TWO_FUNCTION_MODULE.size - 1)

        ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(emptyList(), observer.preludeFunctionCounts)
        assertEquals(0, observer.remainders)
    }

    @Test
    fun `a module without a function type for every body is decoded without the observer`() = runTest {
        val observer = RecordingObserver()
        // the function section declares one function where the code section has two bodies
        val malformed = TWO_FUNCTION_MODULE.copyOfRange(0, 14) +
            byteArrayOf(0x03, 0x02, 0x01, 0x00) +
            TWO_FUNCTION_MODULE.copyOfRange(19, TWO_FUNCTION_MODULE.size)

        val observed = ParallelWasmModuleDecoder(
            config = ModuleConfig(),
            bytes = malformed,
            taskExecutor = TestParallelTaskExecutor(),
            mode = DecodingMode.PARALLEL,
            availableProcessors = 4,
            observer = observer,
        )

        assertEquals(WasmModuleDecoder(ModuleConfig(), malformed).toString(), observed.toString())
        assertTrue(observed.toString().contains("Err"))
        assertEquals(emptyList(), observer.preludeFunctionCounts)
        assertEquals(0, observer.remainders)
    }

    private fun nopModule(vararg nopCounts: Int): ByteArray {
        val code = nopCounts.fold(uleb(nopCounts.size)) { section, nops ->
            val body = byteArrayOf(0x00) + ByteArray(nops) { NOP.toByte() } + byteArrayOf(0x0B)
            section + uleb(body.size) + body
        }
        val functions = uleb(nopCounts.size) + ByteArray(nopCounts.size)
        val types = byteArrayOf(0x01, 0x60, 0x00, 0x00)
        return byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00) +
            section(0x01, types) +
            section(0x03, functions) +
            section(0x0A, code)
    }

    private fun moduleOf(vararg sections: ByteArray): ByteArray {
        return sections.fold(byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00)) { module, section -> module + section }
    }

    private fun section(
        id: Int,
        content: ByteArray,
    ): ByteArray = byteArrayOf(id.toByte()) + uleb(content.size) + content

    private fun uleb(value: Int): ByteArray {
        val bytes = mutableListOf<Byte>()
        var remaining = value
        do {
            val byte = remaining and 0x7F
            remaining = remaining ushr 7
            bytes += (if (remaining == 0) byte else byte or 0x80).toByte()
        } while (remaining != 0)
        return bytes.toByteArray()
    }

    private class RecordingObserver(
        private val observeBodies: Boolean = true,
        private val beforePrelude: () -> Unit = {},
        private val onBody: () -> Unit = {},
    ) : ModuleDecodeObserver.Bodies {

        val preludeFunctionCounts = mutableListOf<Int>()
        val observed = mutableListOf<Int>()
        val instructionCounts = mutableListOf<Int>()
        val remainderDataSegments = mutableListOf<Int>()
        val remainders: Int
            get() = remainderDataSegments.size

        override fun prelude(module: Module, dataCount: UInt?): Boolean {
            beforePrelude()
            preludeFunctionCounts += module.functions.size
            return observeBodies
        }

        override fun bodyObserver(): FunctionBodyObserver = FunctionBodyObserver { bodyIndex, _, body ->
            onBody()
            observed += bodyIndex
            instructionCounts += body.instructions.size
        }

        override fun remainder(dataSegments: List<DataSegment>) {
            remainderDataSegments += dataSegments.size
        }
    }

    private class LocatingObserver(
        private val beforePrelude: () -> Unit = {},
    ) : ModuleDecodeObserver.LocatedBodies {

        val offsets = mutableMapOf<Int, IntArray>()

        override fun prelude(module: Module, dataCount: UInt?): Boolean {
            beforePrelude()
            return true
        }

        override fun bodyObserver(): LocatedFunctionBodyObserver = LocatedFunctionBodyObserver { bodyIndex, _, _, instructionOffsets ->
            offsets[bodyIndex] = instructionOffsets
        }

        override fun remainder(dataSegments: List<DataSegment>) = Unit
    }

    private class TestParallelTaskExecutor(
        private val reverse: Boolean = false,
        override val parallelism: Int = availableParallelProcessors(),
    ) : ParallelTaskExecutor {

        var taskCount = 0
            private set

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {
            taskCount = tasks.size
            val scope = ParallelTaskScope {}
            val indices = if (reverse) tasks.indices.reversed() else tasks.indices
            val results = arrayOfNulls<Any?>(tasks.size)
            for (index in indices) results[index] = tasks[index](scope)
            @Suppress("UNCHECKED_CAST")
            return results.asList() as List<T>
        }
    }

    private class ConcurrentTaskExecutor : ParallelTaskExecutor {

        override val parallelism: Int = availableParallelProcessors()

        val completed = AtomicInt(0)

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> = withContext(Dispatchers.Default) {
            tasks.map { task ->
                async { task(ParallelTaskScope {}).also { completed.incrementAndFetch() } }
            }.awaitAll()
        }
    }

    private class CancellableTaskExecutor : ParallelTaskExecutor {

        override val parallelism: Int = availableParallelProcessors()

        var cancelled = false

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {
            val scope = ParallelTaskScope { if (cancelled) throw TestCancellation() }
            return tasks.map { task -> task(scope) }
        }
    }

    private class TestCancellation : Exception()

    private companion object {
        const val NOP = 0x01

        val TWO_FUNCTION_MODULE = byteArrayOf(
            0x00,
            0x61,
            0x73,
            0x6D,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x04,
            0x01,
            0x60,
            0x00,
            0x00,
            0x03,
            0x03,
            0x02,
            0x00,
            0x00,
            0x0A,
            0x07,
            0x02,
            0x02,
            0x00,
            0x0B,
            0x02,
            0x00,
            0x0B,
        )

        // the same module with a nop in each body
        val TWO_NOP_FUNCTION_MODULE = TWO_FUNCTION_MODULE.copyOfRange(0, 19) +
            byteArrayOf(0x0A, 0x09, 0x02, 0x03, 0x00, 0x01, 0x0B, 0x03, 0x00, 0x01, 0x0B)
    }
}
