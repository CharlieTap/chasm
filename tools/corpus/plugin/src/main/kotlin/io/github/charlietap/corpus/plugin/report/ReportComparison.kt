package io.github.charlietap.corpus.plugin.report

import io.github.charlietap.corpus.lib.measurement.Measurement
import io.github.charlietap.corpus.lib.measurement.Outcome
import io.github.charlietap.corpus.lib.report.CorpusReport
import io.github.charlietap.corpus.lib.report.EngineSummary
import kotlin.math.exp
import kotlin.math.ln

class ReportComparison(
    private val noisyTargets: Set<String>,
) {

    fun compare(
        before: List<CorpusReport>,
        after: List<CorpusReport>,
    ): Comparison {

        val beforeEngines = engines(before)
        val engines = engines(after).filter { engine -> engine in beforeEngines }

        return Comparison(
            differences = differences(before + after),
            engines = engines.map { engine -> compareEngine(engine, before, after) },
        )
    }

    private fun engines(reports: List<CorpusReport>): List<String> {
        return reports.flatMap { report -> report.summary.map(EngineSummary::engine) }.distinct()
    }

    private fun differences(reports: List<CorpusReport>): List<Difference> {
        return COMPARED_PROPERTIES.map { (property, value) -> Difference(property, reports.map(value).distinct()) }
            .filter { difference -> difference.values.size > 1 }
    }

    private fun compareEngine(
        engine: String,
        before: List<CorpusReport>,
        after: List<CorpusReport>,
    ): EngineComparison {

        val sizes = (before + after).flatMap { report -> report.fixtures }
            .filter { measurement -> measurement.engine == engine }
            .associate { measurement -> measurement.fixture to measurement.binaryBytes }
        val metrics = Metric.entries.mapNotNull { metric ->
            val nanos = { measurement: Measurement -> metricNanos(measurement, metric) }
            compareMetric(metric, medians(before, engine, nanos), medians(after, engine, nanos), sizes)
        }
        val oncePerModule = compareOncePerModule(medians(before, engine, ::oncePerModuleNanos), medians(after, engine, ::oncePerModuleNanos), sizes)

        return EngineComparison(engine, metrics, oncePerModule)
    }

    private fun medians(
        reports: List<CorpusReport>,
        engine: String,
        nanos: (Measurement) -> Long?,
    ): Map<String, Long> {
        return reports.flatMap { report -> report.fixtures }
            .filter { measurement -> measurement.engine == engine && measurement.outcome == Outcome.Passed }
            .mapNotNull { measurement -> nanos(measurement)?.let { value -> measurement.fixture to value } }
            .groupBy({ (fixture, _) -> fixture }, { (_, value) -> value })
            .mapValues { (_, values) -> median(values) }
    }

    private fun metricNanos(
        measurement: Measurement,
        metric: Metric,
    ): Long? {

        val cold = measurement.cold
        val fileOpenToReady = cold.inputNanos + cold.loadNanos + cold.firstInstantiateNanos
        val nanos = when (metric) {
            Metric.Instantiation -> cold.moduleNanos + cold.instantiateNanos
            Metric.ColdExecute -> cold.executeNanos
            Metric.WarmExecute -> measurement.warm?.executeNanos ?: 0
            Metric.FileOpenToReady -> {
                if (cold.loadNanos > 0) {
                    fileOpenToReady
                } else {
                    0
                }
            }
            Metric.CompileToReady -> {
                if (cold.loadNanos > 0 && cold.compileNanos > 0) {
                    cold.compileNanos + fileOpenToReady
                } else {
                    0
                }
            }
            Metric.TimeToFirstResult -> cold.firstResultNanos
            Metric.FirstCall -> cold.firstCallNanos
        }

        return nanos.takeIf { value -> value > 0 }
    }

    private fun oncePerModuleNanos(measurement: Measurement): Long? {
        return measurement.instantiationPair?.let { pair -> pair.firstNanos - pair.secondNanos }
    }

    private fun median(values: List<Long>): Long {

        val sorted = values.sorted()
        val middle = sorted.size / 2

        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) / 2
        } else {
            sorted[middle]
        }
    }

    private fun compareMetric(
        metric: Metric,
        before: Map<String, Long>,
        after: Map<String, Long>,
        sizes: Map<String, Long>,
    ): MetricComparison? {

        val changes = before.keys.filter { fixture -> fixture in after }
            .sorted()
            .map { fixture -> FixtureChange(fixture, before.getValue(fixture), after.getValue(fixture)) }
        val noisy = changes.filter { change -> change.fixture in noisyTargets }
        val compared = changes.filter { change -> change.fixture !in noisyTargets && change.beforeNanos >= FLOOR_NANOS }

        if (compared.isEmpty()) {
            return null
        }

        val ranked = compared.sortedBy(FixtureChange::ratio)
        val bands = if (metric in BANDED_METRICS) {
            compared.groupBy { change -> SizeBand.entries.first { band -> sizes.getValue(change.fixture) < band.maximumBytes } }
                .toSortedMap()
                .map { (band, bandChanges) -> compareBand(band, bandChanges) }
        } else {
            emptyList()
        }

        return MetricComparison(
            metric = metric,
            fixtureCount = compared.size,
            geomean = geomean(compared),
            timeWeighted = compared.sumOf(FixtureChange::afterNanos).toDouble() / compared.sumOf(FixtureChange::beforeNanos),
            fasterCount = compared.count { change -> change.ratio < 1 - CHANGE_THRESHOLD },
            slowerCount = compared.count { change -> change.ratio > 1 + CHANGE_THRESHOLD },
            beforeNanos = compared.sumOf(FixtureChange::beforeNanos),
            afterNanos = compared.sumOf(FixtureChange::afterNanos),
            best = ranked.take(FIXTURES_SHOWN),
            worst = ranked.takeLast(FIXTURES_SHOWN).reversed(),
            noisy = noisy,
            bands = bands,
        )
    }

    private fun compareBand(
        band: SizeBand,
        changes: List<FixtureChange>,
    ): BandComparison {

        val beforeNanos = changes.sumOf(FixtureChange::beforeNanos)
        val afterNanos = changes.sumOf(FixtureChange::afterNanos)

        return BandComparison(band, changes.size, geomean(changes), afterNanos.toDouble() / beforeNanos, beforeNanos, afterNanos)
    }

    private fun compareOncePerModule(
        before: Map<String, Long>,
        after: Map<String, Long>,
        sizes: Map<String, Long>,
    ): SignedComparison? {

        val changes = before.keys.filter { fixture -> fixture in after }
            .sorted()
            .map { fixture -> SignedChange(fixture, before.getValue(fixture), after.getValue(fixture)) }
        val noisy = changes.filter { change -> change.fixture in noisyTargets }
        val compared = changes.filter { change -> change.fixture !in noisyTargets }

        if (compared.isEmpty()) {
            return null
        }

        val ranked = compared.sortedBy(SignedChange::differenceNanos)
        val bands = compared.groupBy { change -> SizeBand.entries.first { band -> sizes.getValue(change.fixture) < band.maximumBytes } }
            .toSortedMap()
            .map { (band, bandChanges) ->
                SignedBandComparison(band, bandChanges.size, bandChanges.sumOf(SignedChange::beforeNanos), bandChanges.sumOf(SignedChange::afterNanos))
            }

        return SignedComparison(
            fixtureCount = compared.size,
            beforeNanos = compared.sumOf(SignedChange::beforeNanos),
            afterNanos = compared.sumOf(SignedChange::afterNanos),
            negativeBefore = compared.count { change -> change.beforeNanos < 0 },
            negativeAfter = compared.count { change -> change.afterNanos < 0 },
            largestIncreases = ranked.takeLast(FIXTURES_SHOWN).reversed().filter { change -> change.differenceNanos > 0 },
            largestDecreases = ranked.take(FIXTURES_SHOWN).filter { change -> change.differenceNanos < 0 },
            noisy = noisy,
            bands = bands,
        )
    }

    private fun geomean(changes: List<FixtureChange>): Double {
        return exp(changes.sumOf { change -> ln(change.ratio) } / changes.size)
    }

    private companion object {
        const val FLOOR_NANOS = 1_000_000L
        const val CHANGE_THRESHOLD = 0.03
        const val FIXTURES_SHOWN = 6
        const val ALL_TARGETS = "all"
        val BANDED_METRICS = setOf(Metric.FileOpenToReady, Metric.CompileToReady, Metric.TimeToFirstResult, Metric.FirstCall)
        val COMPARED_PROPERTIES = listOf<Pair<String, (CorpusReport) -> String>>(
            "environment" to { report -> report.environment.name },
            "model" to { report -> report.environment.machine.model.toString() },
            "phase" to { report -> report.configuration.phase },
            "engines" to { report -> report.summary.map(EngineSummary::engine).sorted().joinToString() },
            "targets" to { report -> report.configuration.targets.sorted().joinToString().ifEmpty { ALL_TARGETS } },
            "warm-ups" to { report -> report.configuration.warmups.toString() },
            "rounds" to { report -> report.configuration.rounds.toString() },
            "DEX input" to { report -> report.configuration.dexInput.name.lowercase() },
            "corpus revision" to { report -> report.configuration.revision },
        )
    }
}
