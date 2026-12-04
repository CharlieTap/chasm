package io.github.charlietap.chasm.corpus

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.corpus.engine.INTERPRETER
import io.github.charlietap.chasm.corpus.engine.Interpreter
import io.github.charlietap.chasm.corpus.fixture.TestRunner
import io.github.charlietap.corpus.lib.CorpusPhase
import io.github.charlietap.corpus.lib.CorpusResult
import io.github.charlietap.corpus.lib.CorpusSettings
import io.github.charlietap.corpus.lib.DexInputKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class FixtureMeasurerTest {

    @Test
    fun `invocation rounds reuse the module prepared for the cold pass while the instantiation pair prepares its own`() {

        val engine = CountingEngine(Interpreter())
        val settings = CorpusSettings(CorpusPhase.INVOCATION, setOf(INTERPRETER), warmups = 1, rounds = 3, dexInput = DexInputKind.MEMORY)
        val measurer = FixtureMeasurer(
            engine,
            settings,
            RuntimeConfig(),
            MedianRounds(settings, NoSettling()),
            NoSettling(),
            ::TestRunner,
        )

        val measured = measurer.measure(fixture(), EMPTY_MODULE)

        assertEquals(CorpusResult.Success, measured.result)
        assertEquals(2, engine.moduleCount)
        assertEquals(7, engine.storeCount)
        assertNotNull(measured.measurement.warm)
    }

    @Test
    fun `instantiation rounds prepare the module again every round`() {

        val engine = CountingEngine(Interpreter())
        val settings = CorpusSettings(CorpusPhase.INSTANTIATION, setOf(INTERPRETER), warmups = 1, rounds = 3, dexInput = DexInputKind.MEMORY)
        val measurer = FixtureMeasurer(
            engine,
            settings,
            RuntimeConfig(),
            MedianRounds(settings, NoSettling()),
            NoSettling(),
            ::TestRunner,
        )

        measurer.measure(fixture(), EMPTY_MODULE)

        assertEquals(6, engine.moduleCount)
    }

    @Test
    fun `the runtime settles before the cold pass and again before the timed rounds`() {

        val events = mutableListOf<String>()
        val settling = RecordingSettling(events)
        val settings = CorpusSettings(CorpusPhase.INVOCATION, setOf(INTERPRETER), warmups = 1, rounds = 2, dexInput = DexInputKind.MEMORY)
        val testRunner: TestRunner = { context, _, _ ->
            events += context.phase.name
            CorpusResult.Success
        }
        val measurer = FixtureMeasurer(Interpreter(), settings, RuntimeConfig(), MedianRounds(settings, settling), settling, testRunner)

        measurer.measure(fixture(), EMPTY_MODULE)

        assertEquals(
            listOf(
                RecordingSettling.SETTLE,
                CorpusPhase.INVOCATION.name,
                CorpusPhase.INVOCATION.name,
                RecordingSettling.SETTLE,
                CorpusPhase.INVOCATION.name,
                CorpusPhase.INVOCATION.name,
                CorpusPhase.INSTANTIATION.name,
                CorpusPhase.INSTANTIATION.name,
            ),
            events,
        )
    }

    @Test
    fun `no rounds leaves the warm timings empty`() {

        val settings = CorpusSettings(CorpusPhase.INVOCATION, setOf(INTERPRETER), warmups = 0, rounds = 0, dexInput = DexInputKind.MEMORY)
        val measurer = FixtureMeasurer(
            Interpreter(),
            settings,
            RuntimeConfig(),
            MedianRounds(settings, NoSettling()),
            NoSettling(),
            ::TestRunner,
        )

        assertNull(measurer.measure(fixture(), EMPTY_MODULE).measurement.warm)
    }

    @Test
    fun `a successful fixture ends with two paired instantiations of a separately prepared module outside the total`() {

        val modules = mutableListOf<Any>()
        val settings = CorpusSettings(CorpusPhase.INVOCATION, setOf(INTERPRETER), warmups = 0, rounds = 0, dexInput = DexInputKind.MEMORY)
        val testRunner: TestRunner = { context, module, _ ->
            modules += module
            val spinNanos = if (context.phase == CorpusPhase.INSTANTIATION) {
                modules.size * 5_000_000L
            } else {
                0
            }
            context.timings.instantiate {
                val start = TimeSource.Monotonic.markNow()
                while (start.elapsedNow().inWholeNanoseconds < spinNanos) {
                }
            }
            CorpusResult.Success
        }
        val measurer = FixtureMeasurer(Interpreter(), settings, RuntimeConfig(), MedianRounds(settings, NoSettling()), NoSettling(), testRunner)

        val wall = TimeSource.Monotonic.markNow()
        val measurement = measurer.measure(fixture(), EMPTY_MODULE).measurement
        val wallNanos = wall.elapsedNow().inWholeNanoseconds
        val pair = assertNotNull(measurement.instantiationPair)

        assertEquals(3, modules.size)
        assertTrue(modules[0] !== modules[1])
        assertTrue(modules[1] === modules[2])
        assertTrue(pair.firstNanos >= 10_000_000, pair.toString())
        assertTrue(pair.secondNanos >= 15_000_000, pair.toString())
        assertTrue(measurement.cold.totalNanos <= wallNanos - pair.firstNanos - pair.secondNanos, "${measurement.cold} of $wallNanos")
        assertTrue(measurement.cold.instantiateNanos < pair.firstNanos, measurement.cold.toString())
    }

    @Test
    fun `a failed cold pass is not followed by the instantiation pair`() {

        val phases = mutableListOf<CorpusPhase>()
        val failure = CorpusResult.Failure("empty", "instantiate", "failed to instantiate wasm")
        val settings = CorpusSettings(CorpusPhase.INVOCATION, setOf(INTERPRETER), warmups = 0, rounds = 0, dexInput = DexInputKind.MEMORY)
        val testRunner: TestRunner = { context, _, _ ->
            phases += context.phase
            failure
        }
        val measurer = FixtureMeasurer(Interpreter(), settings, RuntimeConfig(), MedianRounds(settings, NoSettling()), NoSettling(), testRunner)

        val measured = measurer.measure(fixture(), EMPTY_MODULE)

        assertEquals(failure, measured.result)
        assertEquals(listOf(CorpusPhase.INVOCATION), phases)
        assertNull(measured.measurement.instantiationPair)
    }
}
