package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.files.Path
import platform.posix.symlink

internal actual fun createDirectoryLink(
    path: Path,
    target: Path,
): Boolean {
    return symlink(target.toString(), path.toString()) == 0
}
