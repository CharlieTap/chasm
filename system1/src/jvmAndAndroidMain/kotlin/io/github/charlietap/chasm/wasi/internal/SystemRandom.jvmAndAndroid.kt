package io.github.charlietap.chasm.wasi.internal

import java.security.SecureRandom

private val secureRandom = SecureRandom()

internal actual fun fillWithEntropy(
    destination: ByteArray,
    start: Int,
    end: Int,
) {
    if (start == 0 && end == destination.size) {
        secureRandom.nextBytes(destination)
    } else {
        ByteArray(end - start).also(secureRandom::nextBytes).copyInto(destination, start)
    }
}
