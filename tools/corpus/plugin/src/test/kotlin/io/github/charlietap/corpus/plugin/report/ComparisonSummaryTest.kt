package io.github.charlietap.corpus.plugin.report

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ComparisonSummaryTest {

    @Test
    fun `a comparison prints warnings, ratios, totals, rankings and noisy fixtures`() {

        val change = FixtureChange("sqlite3", 10_000_000, 10_000_000)
        val noisy = FixtureChange("lzma_wasm", 10_000_000, 12_000_000)
        val comparison = Comparison(
            differences = listOf(Difference("rounds", listOf("3", "0"))),
            engines = listOf(
                EngineComparison(
                    engine = "interpreter",
                    metrics = listOf(
                        MetricComparison(
                            metric = Metric.ColdExecute,
                            fixtureCount = 1,
                            geomean = 1.0,
                            timeWeighted = 1.0,
                            fasterCount = 0,
                            slowerCount = 0,
                            beforeNanos = 10_000_000,
                            afterNanos = 10_000_000,
                            best = listOf(change),
                            worst = listOf(change),
                            noisy = listOf(noisy),
                            bands = emptyList(),
                        ),
                    ),
                    oncePerModule = null,
                ),
            ),
        )

        val summary = ComparisonSummary().describe(comparison, listOf(File("/before.json")), listOf(File("/after.json")))

        assertEquals(
            """
            Corpus comparison, after / before
              before: /before.json
              after: /after.json
              warning: rounds differs: 3, 0
              interpreter
                cold execute: 1 fixtures >= 1 ms, geomean 1.000, time-weighted 1.000, 0 faster and 0 slower beyond 3 %, total 10.0 -> 10.0 ms
                  best: sqlite3 1.000
                  worst: sqlite3 1.000
                  noisy, not in the ratios: lzma_wasm 1.200
            """.trimIndent(),
            summary,
        )
    }

    @Test
    fun `a view prints each band of fixture size after its rankings`() {

        val change = FixtureChange("sqlite3", 10_000_000, 5_000_000)
        val comparison = Comparison(
            differences = emptyList(),
            engines = listOf(
                EngineComparison(
                    engine = "compiled",
                    metrics = listOf(
                        MetricComparison(
                            metric = Metric.FileOpenToReady,
                            fixtureCount = 1,
                            geomean = 0.5,
                            timeWeighted = 0.5,
                            fasterCount = 1,
                            slowerCount = 0,
                            beforeNanos = 10_000_000,
                            afterNanos = 5_000_000,
                            best = listOf(change),
                            worst = listOf(change),
                            noisy = emptyList(),
                            bands = listOf(BandComparison(SizeBand.Large, 1, 0.5, 0.5, 10_000_000, 5_000_000)),
                        ),
                    ),
                    oncePerModule = null,
                ),
            ),
        )

        val summary = ComparisonSummary().describe(comparison, listOf(File("/before.json")), listOf(File("/after.json")))

        assertEquals(
            """
            Corpus comparison, after / before
              before: /before.json
              after: /after.json
              compiled
                file open to ready: 1 fixtures >= 1 ms, geomean 0.500, time-weighted 0.500, 1 faster and 0 slower beyond 3 %, total 10.0 -> 5.0 ms
                  best: sqlite3 0.500
                  worst: sqlite3 0.500
                  over 1 MB: 1 fixtures, geomean 0.500, time-weighted 0.500, total 10.0 -> 5.0 ms
            """.trimIndent(),
            summary,
        )
    }

    @Test
    fun `the once per module view prints signed totals, the largest changes and each band`() {

        val comparison = Comparison(
            differences = emptyList(),
            engines = listOf(
                EngineComparison(
                    engine = "compiled",
                    metrics = emptyList(),
                    oncePerModule = SignedComparison(
                        fixtureCount = 2,
                        beforeNanos = 7_000_000,
                        afterNanos = -500_000,
                        negativeBefore = 1,
                        negativeAfter = 1,
                        largestIncreases = listOf(SignedChange("zlib", -1_000_000, 1_500_000)),
                        largestDecreases = listOf(SignedChange("sqlite3", 8_000_000, -2_000_000)),
                        noisy = listOf(SignedChange("lzma_wasm", 2_000_000, 0)),
                        bands = listOf(SignedBandComparison(SizeBand.Small, 2, 7_000_000, -500_000)),
                    ),
                ),
            ),
        )

        val summary = ComparisonSummary().describe(comparison, listOf(File("/before.json")), listOf(File("/after.json")))

        assertEquals(
            """
            Corpus comparison, after / before
              before: /before.json
              after: /after.json
              compiled
                once per module, first minus second of a paired instantiation: 2 fixtures, total 7.0 -> -0.5 ms, negative in 1 -> 1 fixtures
                  largest increases: zlib -1.0 -> 1.5 ms
                  largest decreases: sqlite3 8.0 -> -2.0 ms
                  noisy, not in the totals: lzma_wasm 2.0 -> 0.0 ms
                  under 100 KB: 2 fixtures, total 7.0 -> -0.5 ms
            """.trimIndent(),
            summary,
        )
    }
}
