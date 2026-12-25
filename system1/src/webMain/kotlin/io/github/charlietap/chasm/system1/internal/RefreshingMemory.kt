package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.refreshIfChanged

internal inline fun <T> refreshingMemory(
    session: Session,
    call: () -> T,
): T {

    val result = call()
    session.callerMemory?.guard?.let(::refreshIfChanged)
    session.attachMemory()

    return result
}
