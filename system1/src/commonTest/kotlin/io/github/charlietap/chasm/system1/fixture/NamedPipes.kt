package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.files.Path

internal expect fun createNamedPipe(path: Path): Boolean
