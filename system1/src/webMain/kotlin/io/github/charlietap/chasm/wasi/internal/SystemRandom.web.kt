package io.github.charlietap.chasm.wasi.internal

import kotlin.js.js

private const val SCRATCH_SIZE = 4096

private val scratch = Uint8Array(SCRATCH_SIZE)
private val scratchWords = Int32Array(scratch.buffer, 0, SCRATCH_SIZE / Int.SIZE_BYTES)
private val scratchView = DataView(scratch.buffer)

internal actual fun fillWithEntropy(
    destination: ByteArray,
    start: Int,
    end: Int,
) {

    var filled = start
    while (filled < end) {
        val size = minOf(end - filled, SCRATCH_SIZE)
        fillWithEntropy(scratch.subarray(0, size))
        copyOut(scratch, scratchWords, scratchView, 0, destination, filled, size)
        filled += size
    }
}

internal fun fillWithEntropy(destination: Uint8Array): Unit = js(
    """{
    if (destination.buffer.resizable) {
        destination.set(crypto.getRandomValues(new Uint8Array(destination.length)));
    } else {
        crypto.getRandomValues(destination);
    }
}""",
)
