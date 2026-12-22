package io.github.charlietap.chasm.wasi.internal.descriptor

internal interface Pollable : Descriptor {

    val readyToRead: Boolean

    val readyToWrite: Boolean

    val readableBytes: Long

    val writableBytes: Long

    val hangup: Boolean

    suspend fun awaitChange()
}
