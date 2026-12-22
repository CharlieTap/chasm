package io.github.charlietap.chasm.system1.fixture

import kotlinx.cinterop.toKString
import platform.posix.getenv

internal actual fun environmentVariable(name: String): String? {
    return getenv(name)?.toKString()
}
