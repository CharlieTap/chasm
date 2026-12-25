package io.github.charlietap.chasm.wasi.internal.storage

internal class StorageException(
    name: String,
    override val message: String,
) : Exception(message) {

    val isOutOfSpace = name == "QuotaExceededError"
}
