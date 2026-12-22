package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype

internal interface Descriptor {

    val type: Filetype

    @IgnorableReturnValue
    fun close(): Errno
}
