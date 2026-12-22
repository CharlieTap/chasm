package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import kotlinx.io.files.Path

internal actual val directoryOpeners: List<(path: Path) -> Directory> = listOf(::openedDirectory)
