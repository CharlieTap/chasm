package io.github.charlietap.corpus.plugin.report

data class Comparison(
    val differences: List<Difference>,
    val engines: List<EngineComparison>,
)

data class Difference(
    val property: String,
    val values: List<String>,
)

data class EngineComparison(
    val engine: String,
    val metrics: List<MetricComparison>,
    val oncePerModule: SignedComparison?,
)

data class MetricComparison(
    val metric: Metric,
    val fixtureCount: Int,
    val geomean: Double,
    val timeWeighted: Double,
    val fasterCount: Int,
    val slowerCount: Int,
    val beforeNanos: Long,
    val afterNanos: Long,
    val best: List<FixtureChange>,
    val worst: List<FixtureChange>,
    val noisy: List<FixtureChange>,
    val bands: List<BandComparison>,
)

data class BandComparison(
    val band: SizeBand,
    val fixtureCount: Int,
    val geomean: Double,
    val timeWeighted: Double,
    val beforeNanos: Long,
    val afterNanos: Long,
)

data class FixtureChange(
    val fixture: String,
    val beforeNanos: Long,
    val afterNanos: Long,
) {
    val ratio: Double
        get() {
            return afterNanos.toDouble() / beforeNanos
        }
}

data class SignedComparison(
    val fixtureCount: Int,
    val beforeNanos: Long,
    val afterNanos: Long,
    val negativeBefore: Int,
    val negativeAfter: Int,
    val largestIncreases: List<SignedChange>,
    val largestDecreases: List<SignedChange>,
    val noisy: List<SignedChange>,
    val bands: List<SignedBandComparison>,
)

data class SignedBandComparison(
    val band: SizeBand,
    val fixtureCount: Int,
    val beforeNanos: Long,
    val afterNanos: Long,
)

data class SignedChange(
    val fixture: String,
    val beforeNanos: Long,
    val afterNanos: Long,
) {
    val differenceNanos: Long
        get() {
            return afterNanos - beforeNanos
        }
}

enum class Metric(val label: String) {
    Instantiation("instantiation"),
    ColdExecute("cold execute"),
    WarmExecute("warm execute"),
    FileOpenToReady("file open to ready"),
    CompileToReady("compile to ready"),
    TimeToFirstResult("time to first result"),
    FirstCall("first call"),
}

enum class SizeBand(
    val label: String,
    val maximumBytes: Long,
) {
    Small("under 100 KB", 100L * 1024),
    Medium("100 KB to 1 MB", 1024L * 1024),
    Large("over 1 MB", Long.MAX_VALUE),
}
