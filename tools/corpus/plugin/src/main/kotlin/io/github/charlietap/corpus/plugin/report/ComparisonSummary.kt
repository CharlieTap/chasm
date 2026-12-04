package io.github.charlietap.corpus.plugin.report

import java.io.File

class ComparisonSummary {

    fun describe(
        comparison: Comparison,
        before: List<File>,
        after: List<File>,
    ): String {

        val files = listOf(
            "Corpus comparison, after / before",
            "  before: ${before.joinToString { file -> file.absolutePath }}",
            "  after: ${after.joinToString { file -> file.absolutePath }}",
        )
        val warnings = comparison.differences.map { difference ->
            "  warning: ${difference.property} differs: ${difference.values.joinToString()}"
        }
        val engines = comparison.engines.map { engine -> describeEngine(engine) }

        return (files + warnings + engines).joinToString("\n")
    }

    private fun describeEngine(engine: EngineComparison): String {

        val header = "  ${engine.engine}"
        val metrics = engine.metrics.map { metric -> describeMetric(metric) }
        val oncePerModule = listOfNotNull(engine.oncePerModule?.let { comparison -> describeOncePerModule(comparison) })

        return (listOf(header) + metrics + oncePerModule).joinToString("\n")
    }

    private fun describeOncePerModule(comparison: SignedComparison): String {

        val totals = "    once per module, first minus second of a paired instantiation: ${comparison.fixtureCount} fixtures, " +
            "total ${milliseconds(comparison.beforeNanos)} -> ${milliseconds(comparison.afterNanos)} ms, " +
            "negative in ${comparison.negativeBefore} -> ${comparison.negativeAfter} fixtures"
        val increases = "      largest increases: ${describeSignedChanges(comparison.largestIncreases)}"
        val decreases = "      largest decreases: ${describeSignedChanges(comparison.largestDecreases)}"
        val noisy = if (comparison.noisy.isEmpty()) {
            emptyList()
        } else {
            listOf("      noisy, not in the totals: ${describeSignedChanges(comparison.noisy)}")
        }
        val bands = comparison.bands.map { band ->
            "      ${band.band.label}: ${band.fixtureCount} fixtures, total ${milliseconds(band.beforeNanos)} -> ${milliseconds(band.afterNanos)} ms"
        }

        return (listOf(totals, increases, decreases) + noisy + bands).joinToString("\n")
    }

    private fun describeSignedChanges(changes: List<SignedChange>): String {
        return changes.joinToString { change ->
            "${change.fixture} ${milliseconds(change.beforeNanos)} -> ${milliseconds(change.afterNanos)} ms"
        }
    }

    private fun describeMetric(metric: MetricComparison): String {

        val ratios = "    ${metric.metric.label}: ${metric.fixtureCount} fixtures >= 1 ms, " +
            "geomean ${ratio(metric.geomean)}, time-weighted ${ratio(metric.timeWeighted)}, " +
            "${metric.fasterCount} faster and ${metric.slowerCount} slower beyond 3 %, " +
            "total ${milliseconds(metric.beforeNanos)} -> ${milliseconds(metric.afterNanos)} ms"
        val best = "      best: ${describeChanges(metric.best)}"
        val worst = "      worst: ${describeChanges(metric.worst)}"
        val noisy = if (metric.noisy.isEmpty()) {
            emptyList()
        } else {
            listOf("      noisy, not in the ratios: ${describeChanges(metric.noisy)}")
        }

        val bands = metric.bands.map { band ->
            "      ${band.band.label}: ${band.fixtureCount} fixtures, geomean ${ratio(band.geomean)}, " +
                "time-weighted ${ratio(band.timeWeighted)}, total ${milliseconds(band.beforeNanos)} -> ${milliseconds(band.afterNanos)} ms"
        }

        return (listOf(ratios, best, worst) + noisy + bands).joinToString("\n")
    }

    private fun describeChanges(changes: List<FixtureChange>): String {
        return changes.joinToString { change -> "${change.fixture} ${ratio(change.ratio)}" }
    }

    private fun ratio(value: Double): String {
        return "%.3f".format(value)
    }

    private fun milliseconds(nanos: Long): String {
        return "%.1f".format(nanos / NANOS_PER_MILLISECOND)
    }

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000.0
    }
}
