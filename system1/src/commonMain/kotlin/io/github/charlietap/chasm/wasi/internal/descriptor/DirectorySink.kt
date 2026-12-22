package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Filetype

internal fun interface DirectorySink {

    fun accept(
        nextCookie: Long,
        inode: Long,
        type: Filetype,
        name: String,
    ): Boolean
}
