package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.embedding.shapes.fold
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiOutput
import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.system1.start
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal actual fun fileBytesOrNull(path: String): ByteArray? {

    val file = Path(path)

    return if (SystemFileSystem.exists(file)) file.readBytes() else null
}

internal actual suspend fun programOutcomes(
    program: String,
    manifest: ProgramManifest,
): List<ProgramOutcome> {
    return engines.map { engine ->
        withTemporaryDirectory { directory -> programOutcome(engine, Path(program), manifest, directory) }
    }
}

private suspend fun programOutcome(
    engine: TestEngine,
    program: Path,
    manifest: ProgramManifest,
    directory: Path,
): ProgramOutcome {

    val preopens = manifest.root?.let { root ->
        Path(checkNotNull(program.parent), root).copyTree(directory)
        listOf(PreopenDirectory(hostPath = directory.toString(), guestPath = "/"))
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
        val result = guest.wasi.start(guest.store, guest.instance)
        guest.wasi.close()

        ProgramOutcome(
            engine = engine.name,
            result = result.fold(
                onSuccess = { exitCode -> "exit $exitCode" },
                onError = { error -> error.toString() },
            ),
            stdout = output.await().decodeToString(),
            stderr = errors.await().decodeToString(),
        )
    }
}
