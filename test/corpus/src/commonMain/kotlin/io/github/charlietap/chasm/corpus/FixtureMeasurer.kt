package io.github.charlietap.chasm.corpus

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.corpus.engine.Engine
import io.github.charlietap.chasm.corpus.fixture.FixtureContext
import io.github.charlietap.chasm.corpus.fixture.TestRunner
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.corpus.lib.CorpusPhase
import io.github.charlietap.corpus.lib.CorpusResult
import io.github.charlietap.corpus.lib.CorpusSettings
import io.github.charlietap.corpus.lib.fixture.Fixture
import io.github.charlietap.corpus.lib.measurement.InstantiationPair
import kotlinx.coroutines.runBlocking
import kotlin.time.TimeSource

internal class FixtureMeasurer(
    private val engine: Engine,
    private val settings: CorpusSettings,
    private val config: RuntimeConfig,
    private val rounds: Rounds,
    private val settling: RuntimeSettling,
    private val testRunner: TestRunner,
) : Measurer {

    override fun measure(
        fixture: Fixture,
        bytes: ByteArray,
    ): MeasuredFixture {

        settling.settle()

        val start = TimeSource.Monotonic.markNow()
        val coldRecorder = CorpusTimingRecorder()
        val context = FixtureContext(fixture, settings.phase, engine, config, coldRecorder)
        val module = prepare(context, bytes)
        val result = exercise(context, module)
        val cold = coldRecorder.timings(start.elapsedNow().inWholeNanoseconds)

        val warm = if (result == CorpusResult.Success) {
            rounds.warm { timings -> round(fixture, bytes, module, timings) }
        } else {
            null
        }

        val instantiationPair = if (result == CorpusResult.Success) {
            instantiationPair(fixture, bytes)
        } else {
            null
        }

        val measurement = measurement(fixture, engine.name(), bytes, coldRecorder.moduleBuildCount, result, cold, warm)

        return MeasuredFixture(result, measurement.copy(instantiationPair = instantiationPair))
    }

    private fun instantiationPair(
        fixture: Fixture,
        bytes: ByteArray,
    ): InstantiationPair {

        val recorder = CorpusTimingRecorder()
        val context = FixtureContext(fixture, CorpusPhase.INSTANTIATION, engine, config, recorder)
        val module = prepare(context, bytes)
        val test = fixture.tests.withIndex().firstOrNull()

        val first = testRunner(context, module, test)
        check(first == CorpusResult.Success) { "the first of the paired instantiations did not repeat the cold result: $first" }
        val firstNanos = recorder.timings(0).instantiateNanos

        val second = testRunner(context, module, test)
        check(second == CorpusResult.Success) { "the second of the paired instantiations did not repeat the cold result: $second" }
        val secondNanos = recorder.timings(0).instantiateNanos - firstNanos

        return InstantiationPair(firstNanos, secondNanos)
    }

    private fun round(
        fixture: Fixture,
        bytes: ByteArray,
        module: Module,
        timings: CorpusTimingRecorder,
    ): CorpusResult {

        val context = FixtureContext(fixture, settings.phase, engine, config, timings)
        val subject = if (settings.phase == CorpusPhase.INSTANTIATION) {
            prepare(context, bytes)
        } else {
            module
        }

        return exercise(context, subject)
    }

    private fun prepare(
        context: FixtureContext,
        bytes: ByteArray,
    ): Module {
        return context.timings.module {
            runBlocking { engine.module(bytes, config, context.timings) }
        }
    }

    private fun exercise(
        context: FixtureContext,
        module: Module,
    ): CorpusResult {

        val fixture = context.fixture
        if (fixture.tests.isEmpty()) {
            return testRunner(context, module, null)
        }

        fixture.tests.withIndex().forEach { test ->
            val result = testRunner(context, module, test)
            if (result != CorpusResult.Success) {
                return result
            }
        }

        return CorpusResult.Success
    }
}
