package io.github.charlietap.chasm.corpus.wasi

import io.github.charlietap.chasm.corpus.value.decodeFixtureBytes
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.wasi
import io.github.charlietap.chasm.wasi.WasiClock
import io.github.charlietap.chasm.wasi.WasiError
import io.github.charlietap.chasm.wasi.WasiInput
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.WasiPipe
import io.github.charlietap.chasm.wasi.WasiPreopen
import io.github.charlietap.corpus.lib.fixture.FixtureWasiPreview1Host
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

internal typealias CorpusWasiFactory = (Store, FixtureWasiPreview1Host) -> ChasmResult<CorpusWasi, WasiError>

internal fun CorpusWasiFactory(
    store: Store,
    host: FixtureWasiPreview1Host,
): ChasmResult<CorpusWasi, WasiError> {

    val input = host.stdin?.let(::decodeFixtureBytes) ?: ByteArray(0)
    val stdin = WasiPipe(capacity = maxOf(input.size, 1))
    val stdout = WasiPipe(capacity = OUTPUT_CAPACITY)
    val stderr = WasiPipe(capacity = OUTPUT_CAPACITY)
    val _ = runBlocking { stdin.write(input) }
    stdin.close()

    val directories = host.preopenedDirectories.map { TemporaryDirectory() }
    val preopens = host.preopenedDirectories.values.zip(directories) { guestPath, directory ->
        WasiPreopen(directory.path.toString(), guestPath)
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

    return when (val created = wasi(store, config)) {
        is ChasmResult.Success -> {
            ChasmResult.Success(CorpusWasi(created.result, directories, CapturedOutput(stdout), CapturedOutput(stderr)))
        }
        is ChasmResult.Error -> {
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
