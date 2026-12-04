package io.github.charlietap.corpus.lib

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class DexInputKind {
    @SerialName("jar")
    JAR,

    @SerialName("memory")
    MEMORY,

    @SerialName("fixed")
    FIXED,
}

data class CorpusSettings(
    val phase: CorpusPhase,
    val engines: Set<String>,
    val warmups: Int,
    val rounds: Int,
    val dexInput: DexInputKind,
)
