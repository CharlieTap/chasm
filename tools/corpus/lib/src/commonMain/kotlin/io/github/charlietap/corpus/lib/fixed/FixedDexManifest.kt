package io.github.charlietap.corpus.lib.fixed

import kotlinx.serialization.Serializable

@Serializable
data class FixedDexManifest(
    val jars: List<FixedDexManifestEntry>,
)

@Serializable
data class FixedDexManifestEntry(
    val fixture: String,
    val version: String,
    val path: String,
    val compileConfig: String,
    val className: String,
    val sha256: String,
)
