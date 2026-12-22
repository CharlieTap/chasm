package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.files.Path
import platform.posix.system

internal actual fun createDirectoryLink(
    path: Path,
    target: Path,
): Boolean {
    return system("mklink /J \"$path\" \"$target\" > NUL") == 0
}
