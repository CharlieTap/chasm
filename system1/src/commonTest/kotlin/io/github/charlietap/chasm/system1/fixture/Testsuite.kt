package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.WasiPipe
import io.github.charlietap.chasm.wasi.WasiPreopen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.assertEquals

@Serializable
private data class ProgramManifest(
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val root: String? = null,
    val stdout: String? = null,
    @SerialName("exit_code") val exitCode: Int = 0,
)

private data class ProgramOutcome(
    val result: ChasmResult<Int, *>,
    val stdout: String,
    val stderr: String,
)

internal expect fun environmentVariable(name: String): String?

internal fun testsuiteProgram(name: String): TestResult {
    return runTest {

        val program = Path(checkNotNull(environmentVariable("WASI_TESTSUITE")), name)
        val manifestPath = Path("$program.json")
        val manifest = if (SystemFileSystem.exists(manifestPath)) {
            Json.decodeFromString<ProgramManifest>(manifestPath.readBytes().decodeToString())
        } else {
            ProgramManifest()
        }

        for (engine in engines) {

            val outcome = withTemporaryDirectory { directory -> runProgram(engine, program, manifest, directory) }

            assertEquals(ChasmResult.Success(manifest.exitCode), outcome.result, "${engine.name}: ${outcome.stderr}")
            manifest.stdout?.let { expected -> assertEquals(expected, outcome.stdout, engine.name) }
        }
    }
}

private suspend fun runProgram(
    engine: TestEngine,
    program: Path,
    manifest: ProgramManifest,
    directory: Path,
): ProgramOutcome {

    val preopens = manifest.root?.let { root ->
        Path(checkNotNull(program.parent), root).copyTree(directory)
        listOf(WasiPreopen(hostPath = directory.toString(), guestPath = "/"))
    }
    val stdout = WasiPipe()
    val stderr = WasiPipe()
    val config = WasiConfig(
        arguments = listOf(program.name) + manifest.args,
        environment = manifest.env,
        preopens = preopens.orEmpty(),
        stdout = WasiOutput.Pipe(stdout),
        stderr = WasiOutput.Pipe(stderr),
    )

    return coroutineScope {

        val guest = guest(engine, Path("$program.wasm").readBytes(), config)
        val output = async { stdout.readToEnd() }
        val errors = async { stderr.readToEnd() }
        val result = guest.wasi.start(guest.instance)
        guest.wasi.close()

        ProgramOutcome(result, output.await().decodeToString(), errors.await().decodeToString())
    }
}
