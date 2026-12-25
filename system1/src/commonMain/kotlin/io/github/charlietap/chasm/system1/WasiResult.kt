package io.github.charlietap.chasm.system1

import kotlin.jvm.JvmInline

public sealed interface WasiResult<out T, out E> {

    @JvmInline
    public value class Success<out T>(public val result: T) : WasiResult<T, Nothing>

    @JvmInline
    public value class Error<out E>(public val error: E) : WasiResult<Nothing, E>
}

@IgnorableReturnValue
public fun <T, E> WasiResult<T, E>.expect(message: String): T {
    return when (this) {
        is WasiResult.Success -> result
        is WasiResult.Error -> throw IllegalStateException("$message: $error")
    }
}
