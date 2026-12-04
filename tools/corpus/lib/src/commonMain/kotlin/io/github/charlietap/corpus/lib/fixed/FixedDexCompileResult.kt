package io.github.charlietap.corpus.lib.fixed

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface FixedDexCompileResult {

    val jar: String

    @Serializable
    @SerialName("compiled")
    data class Compiled(
        override val jar: String,
        val className: String,
        val compileConfig: String,
    ) : FixedDexCompileResult

    @Serializable
    @SerialName("failed")
    data class Failed(
        override val jar: String,
        val reason: String,
    ) : FixedDexCompileResult
}
