package io.github.charlietap.chasm.system1.fixture

internal actual fun environmentVariable(name: String): String? {
    return System.getenv(name)
}
