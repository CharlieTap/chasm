package io.github.charlietap.klaas.internal

internal fun IntArray.grown(required: Int): IntArray {
    return copyOf(maxOf(size * 2, required))
}

internal fun LongArray.grown(required: Int): LongArray {
    return copyOf(maxOf(size * 2, required))
}

internal fun ByteArray.grown(required: Int): ByteArray {
    return copyOf(maxOf(size * 2, required))
}
