package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.files.Path

internal expect fun createDirectoryLink(
    path: Path,
    target: Path,
): Boolean
