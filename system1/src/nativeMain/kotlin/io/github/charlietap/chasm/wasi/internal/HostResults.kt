package io.github.charlietap.chasm.wasi.internal

internal fun errnoOf(result: Long): Errno {
    return if (result < 0) Errno.entries[(-result).toInt()] else Errno.SUCCESS
}

internal inline fun <T> outcomeOf(
    result: Long,
    convert: (result: Long) -> T,
): Outcome<T> {
    return if (result < 0) errnoOf(result) else Value(convert(result))
}
