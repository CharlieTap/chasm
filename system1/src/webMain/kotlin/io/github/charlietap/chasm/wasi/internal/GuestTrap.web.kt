package io.github.charlietap.chasm.wasi.internal

internal actual class GuestTrap actual constructor(reason: String) : Exception(reason)
