package io.github.charlietap.chasm.system1.fixture

import kotlinx.cinterop.convert
import kotlinx.io.files.Path
import platform.posix.mkfifo

internal actual fun createNamedPipe(path: Path): Boolean {
    return mkfifo(path.toString(), "600".toInt(radix = 8).convert()) == 0
}
