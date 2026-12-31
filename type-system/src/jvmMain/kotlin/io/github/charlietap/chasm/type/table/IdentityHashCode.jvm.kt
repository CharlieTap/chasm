package io.github.charlietap.chasm.type.table

internal actual fun identityHashCode(value: Any): Int {
    return System.identityHashCode(value)
}
