package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Filetype

internal expect fun hostFile(
    handle: Int,
    type: Filetype,
    descriptorFlags: Int,
): File
