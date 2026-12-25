package io.github.charlietap.chasm.corpus.wasi

import io.github.charlietap.chasm.corpus.value.decodeFixtureBytes
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiInput
import io.github.charlietap.chasm.system1.WasiOutput
import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.system1.WasiResult
import io.github.charlietap.chasm.system1.wasi
import io.github.charlietap.corpus.lib.fixture.FixtureWasiPreview1Host
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

internal typealias CorpusWasiFactory = (FixtureWasiPreview1Host) -> WasiResult<CorpusWasi, PreopenError>

internal fun CorpusWasiFactory(host: FixtureWasiPreview1Host): WasiResult<CorpusWasi, PreopenError> {

    val input = host.stdin?.let(::decodeFixtureBytes) ?: ByteArray(0)
    val stdin = WasiPipe(capacity = maxOf(input.size, 1))
    val stdout = WasiPipe(capacity = OUTPUT_CAPACITY)
    val stderr = WasiPipe(capacity = OUTPUT_CAPACITY)
    val _ = runBlocking { stdin.write(input) }
    stdin.close()

    val directories = host.preopenedDirectories.map { TemporaryDirectory() }
    val preopens = host.preopenedDirectories.values.zip(directories) { guestPath, directory ->
        PreopenDirectory(directory.path.toString(), guestPath)
    }
    val config = WasiConfig(
        arguments = host.commandArgs,
        environment = host.systemEnv,
        preopens = preopens,
        stdin = WasiInput.Pipe(stdin),
        stdout = WasiOutput.Pipe(stdout),
        stderr = WasiOutput.Pipe(stderr),
        realtime = CountingClock(),
        monotonic = CountingClock(),
        random = ZeroRandom(),
    )

    return when (val created = runBlocking { wasi(config) }) {
        is WasiResult.Success -> {
            WasiResult.Success(CorpusWasi(created.result, directories, CapturedOutput(stdout), CapturedOutput(stderr)))
        }
        is WasiResult.Error -> {
            directories.forEach(TemporaryDirectory::delete)
            created
        }
    }
}

private class CountingClock : WasiClock {

    private var nanoseconds = 0L

    override fun nanoseconds(): Long {
        return ++nanoseconds
    }
}

private class ZeroRandom : Random() {

    override fun nextBits(bitCount: Int): Int {
        return 0
    }
}

private const val OUTPUT_CAPACITY = 16 * 1024 * 1024
