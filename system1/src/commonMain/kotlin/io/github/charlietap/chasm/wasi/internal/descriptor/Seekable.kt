package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion

internal interface Seekable : Descriptor {

    fun seek(
        offset: Long,
        origin: Int,
    ): Completion

    fun tell(): Completion
}
