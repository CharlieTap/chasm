package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Value

internal fun <T> Outcome<T>.opened(): T {
    return when (this) {
        is Value -> value
        is Errno -> error("not opened: $this")
    }
}
