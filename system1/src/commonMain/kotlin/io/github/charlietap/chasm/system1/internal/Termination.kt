package io.github.charlietap.chasm.system1.internal

internal sealed interface Termination {

    data class Exit(val code: Int) : Termination

    data object Cancelled : Termination
}
