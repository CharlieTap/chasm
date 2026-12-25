package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno

internal interface TreeStorage {

    fun markChanged()

    fun sync(): Errno
}
