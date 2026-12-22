package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Filetype

internal actual fun hostFile(
    handle: Int,
    type: Filetype,
    descriptorFlags: Int,
): File {
    return WindowsFile(handle, type, descriptorFlags)
}
