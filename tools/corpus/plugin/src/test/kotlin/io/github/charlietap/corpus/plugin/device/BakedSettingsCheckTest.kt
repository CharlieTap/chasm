package io.github.charlietap.corpus.plugin.device

import io.github.charlietap.corpus.lib.DexInputKind
import io.github.charlietap.corpus.lib.report.CorpusConfiguration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class BakedSettingsCheckTest {

    @Test
    fun `equal settings give no mismatch`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))
        val requested = RequestedSettings("invocation", setOf("interpreter", "compiled"), 3, 5, DexInputKind.JAR)

        assertEquals(emptyList(), BakedSettingsCheck(Json).mismatches(runJson, requested))
    }

    @Test
    fun `nothing requested gives no mismatch`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.FIXED))

        assertEquals(emptyList(), BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, null, null, null, null)))
    }

    @Test
    fun `a different round count is named with both values`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))

        assertEquals(
            listOf("rounds: the APK was built with 5, the run asks for 3"),
            BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, null, null, 3, null)),
        )
    }

    @Test
    fun `the same engines in another order match`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))

        assertEquals(
            emptyList(),
            BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, setOf("compiled", "interpreter"), null, null, null)),
        )
    }

    @Test
    fun `a missing engine is named with both sets`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))

        assertEquals(
            listOf("engines: the APK was built with [interpreter, compiled], the run asks for [compiled]"),
            BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, setOf("compiled"), null, null, null)),
        )
    }

    @Test
    fun `a different dex input is named in lower case`() {

        val runJson = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))

        assertEquals(
            listOf("dexInput: the APK was built with jar, the run asks for fixed"),
            BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, null, null, null, DexInputKind.FIXED)),
        )
    }

    @Test
    fun `a run json without dex input is treated as memory`() {

        val encoded = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))
        val runJson = JsonObject(Json.parseToJsonElement(encoded).jsonObject.minus("dexInput")).toString()

        assertEquals(
            listOf("dexInput: the APK was built with memory, the run asks for jar"),
            BakedSettingsCheck(Json).mismatches(runJson, RequestedSettings(null, null, null, null, DexInputKind.JAR)),
        )
    }

    @Test
    fun `a run json from an apk built with pinning is checked like any other`() {

        val encoded = Json.encodeToString(CorpusConfiguration.serializer(), configuration(DexInputKind.JAR))
        val runJson = JsonObject(
            Json.parseToJsonElement(encoded).jsonObject + mapOf("pin" to JsonPrimitive(true), "pinScope" to JsonPrimitive("fixture")),
        ).toString()

        assertEquals(
            emptyList(),
            BakedSettingsCheck(Json { ignoreUnknownKeys = true }).mismatches(runJson, RequestedSettings("invocation", null, 3, 5, DexInputKind.JAR)),
        )
    }

    private fun configuration(dexInput: DexInputKind): CorpusConfiguration {
        return CorpusConfiguration(
            repositoryUrl = "https://github.com/CharlieTap/wasm-corpus.git",
            revision = "13f6c9049f35df5430516691f9ee0a69ad5d573a",
            phase = "invocation",
            engines = listOf("interpreter", "compiled"),
            warmups = 3,
            rounds = 5,
            dexInput = dexInput,
            versions = listOf("1.0"),
            languages = emptyList(),
            requiredFeatures = emptyList(),
            excludedFeatures = emptyList(),
            tags = emptyList(),
            excludedTags = emptyList(),
            size = null,
            duration = null,
            targets = emptyList(),
            excludedTargets = emptyList(),
        )
    }
}
