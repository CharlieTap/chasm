package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory

internal expect fun openPreopen(preopen: PreopenDirectory): Outcome<Directory>

internal expect fun standardInput(): Descriptor

internal expect fun standardOutput(): Descriptor

internal expect fun standardError(): Descriptor
