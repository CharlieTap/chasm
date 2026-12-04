package io.github.charlietap.corpus.lib.report

import io.github.charlietap.corpus.lib.DexInputKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class CorpusConfigurationSerializationTest {

    @Test
    fun `a configuration recorded before the dex input existed decodes as memory`() {

        val encoded = Json.encodeToString(CorpusConfiguration.serializer(), configuration())
        val withoutDexInput = JsonObject(Json.parseToJsonElement(encoded).jsonObject.minus("dexInput"))

        val decoded = Json.decodeFromString(CorpusConfiguration.serializer(), withoutDexInput.toString())

        assertEquals(DexInputKind.MEMORY, decoded.dexInput)
    }

    @Test
    fun `a configuration recorded with pinning decodes without it`() {

        val encoded = Json.encodeToString(CorpusConfiguration.serializer(), configuration())
        val pinned = JsonObject(
            Json.parseToJsonElement(encoded).jsonObject + mapOf("pin" to JsonPrimitive(true), "pinScope" to JsonPrimitive("execute")),
        )

        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(CorpusConfiguration.serializer(), pinned.toString())

        assertEquals(configuration(), decoded)
    }

    @Test
    fun `a jar configuration round trips in lower case`() {

        val configuration = configuration().copy(dexInput = DexInputKind.JAR)

        val encoded = Json.encodeToString(CorpusConfiguration.serializer(), configuration)
        val fields = Json.parseToJsonElement(encoded).jsonObject

        assertEquals("jar", fields.getValue("dexInput").jsonPrimitive.content)
        assertEquals(configuration, Json.decodeFromString(CorpusConfiguration.serializer(), encoded))
    }

    private fun configuration(): CorpusConfiguration {
        return CorpusConfiguration(
            repositoryUrl = "https://github.com/CharlieTap/wasm-corpus.git",
            revision = "13f6c9049f35df5430516691f9ee0a69ad5d573a",
            phase = "invocation",
            engines = listOf("compiled"),
            warmups = 0,
            rounds = 0,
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
