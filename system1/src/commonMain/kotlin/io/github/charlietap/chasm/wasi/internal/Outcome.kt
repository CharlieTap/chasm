package io.github.charlietap.chasm.wasi.internal

internal sealed interface Outcome<out T>

internal data class Value<T>(val value: T) : Outcome<T>
