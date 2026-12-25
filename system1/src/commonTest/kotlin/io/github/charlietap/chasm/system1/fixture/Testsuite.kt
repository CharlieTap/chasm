package io.github.charlietap.chasm.system1.fixture

import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.assertEquals

@Serializable
internal data class ProgramManifest(
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val root: String? = null,
    val stdout: String? = null,
    @SerialName("exit_code") val exitCode: Int = 0,
)

internal data class ProgramOutcome(
    val engine: String,
    val result: String,
    val stdout: String,
    val stderr: String,
)

internal expect fun environmentVariable(name: String): String?

internal expect fun fileBytesOrNull(path: String): ByteArray?

internal expect suspend fun programOutcomes(
    program: String,
    manifest: ProgramManifest,
): List<ProgramOutcome>

internal fun testsuiteProgram(name: String): TestResult {
    return runTest {

        val program = "${checkNotNull(environmentVariable("WASI_TESTSUITE"))}/$name"
        val manifest = fileBytesOrNull("$program.json")
            ?.let { bytes -> Json.decodeFromString<ProgramManifest>(bytes.decodeToString()) }
            ?: ProgramManifest()

        for (outcome in programOutcomes(program, manifest)) {
            assertEquals("exit ${manifest.exitCode}", outcome.result, "${outcome.engine}: ${outcome.stderr}")
            manifest.stdout?.let { expected -> assertEquals(expected, outcome.stdout, outcome.engine) }
        }
    }
}
