package io.github.charlietap.corpus.plugin.device

import io.github.charlietap.corpus.lib.DexInputKind
import io.github.charlietap.corpus.lib.report.CorpusConfiguration
import kotlinx.serialization.json.Json
import java.io.Serializable

class RequestedSettings(
    val phase: String?,
    val engines: Set<String>?,
    val warmups: Int?,
    val rounds: Int?,
    val dexInput: DexInputKind?,
) : Serializable

class BakedSettingsCheck(
    private val json: Json,
) {

    fun mismatches(
        runJson: String,
        requested: RequestedSettings,
    ): List<String> {

        val baked = json.decodeFromString(CorpusConfiguration.serializer(), runJson)

        return listOfNotNull(
            mismatch("phase", baked.phase, requested.phase),
            mismatch("engines", baked.engines.toSet(), requested.engines),
            mismatch("warmups", baked.warmups, requested.warmups),
            mismatch("rounds", baked.rounds, requested.rounds),
            mismatch("dexInput", serialName(baked.dexInput), requested.dexInput?.let(::serialName)),
        )
    }

    private fun <T> mismatch(
        name: String,
        baked: T,
        requested: T?,
    ): String? {

        if (requested == null || requested == baked) {
            return null
        }

        return "$name: the APK was built with $baked, the run asks for $requested"
    }

    private fun serialName(dexInput: DexInputKind): String {
        return DexInputKind.serializer().descriptor.getElementName(dexInput.ordinal)
    }
}
