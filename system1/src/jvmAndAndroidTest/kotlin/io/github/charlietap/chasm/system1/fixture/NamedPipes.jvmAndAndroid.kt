package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.files.Path
import java.io.IOException

internal actual fun createNamedPipe(path: Path): Boolean {
    return try {
        ProcessBuilder("mkfifo", path.toString()).start().waitFor() == 0
    } catch (_: IOException) {
        false
    }
}
