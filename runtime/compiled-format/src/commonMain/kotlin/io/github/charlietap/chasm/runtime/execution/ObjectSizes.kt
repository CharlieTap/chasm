package io.github.charlietap.chasm.runtime.execution

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
const val I31_BYTES = 16L

@InternalChasmApi
fun arrayBytes(
    length: Int,
    shift: Int,
): Long {
    return (length.toLong() shl shift) + ARRAY_OVERHEAD
}

@InternalChasmApi
fun exceptionBytes(
    words: Int,
    references: Int,
): Long {
    return EXCEPTION_HEADER_BYTES + words.toLong() * Long.SIZE_BYTES + references.toLong() * EXCEPTION_REFERENCE_BYTES
}

private const val EXCEPTION_HEADER_BYTES = 64L

private const val EXCEPTION_REFERENCE_BYTES = 4L
