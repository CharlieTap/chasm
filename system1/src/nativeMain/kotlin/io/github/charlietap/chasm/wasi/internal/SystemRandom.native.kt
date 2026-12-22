package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.wasi.internal.host.s1_random
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned

internal actual fun fillWithEntropy(
    destination: ByteArray,
    start: Int,
    end: Int,
) {

    if (start == end) {
        return
    }

    val outcome = destination.usePinned { pinned -> s1_random(pinned.addressOf(start), (end - start).toLong()) }
    check(outcome == 0L) { "the platform has no source of random bytes" }
}
