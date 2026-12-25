package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.WasiPipe

internal fun WasiPipe.guestWrites(source: ByteArray): Int {
    return putBytes(source.size) { bytes, start, size, done ->
        source.copyInto(bytes, start, done, done + size)
    }
}

internal fun WasiPipe.guestReads(limit: Int): ByteArray {

    val destination = ByteArray(limit)
    val count = takeBytes(limit) { bytes, start, size, done ->
        bytes.copyInto(destination, done, start, start + size)
    }

    return destination.copyOf(count)
}

internal suspend fun WasiPipe.readToEnd(): ByteArray {

    val chunks = ArrayList<ByteArray>()
    val chunk = ByteArray(8192)
    var count = read(chunk)
    while (count >= 0) {
        chunks += chunk.copyOf(count)
        count = read(chunk)
    }

    return chunks.fold(ByteArray(0)) { received, part -> received + part }
}
