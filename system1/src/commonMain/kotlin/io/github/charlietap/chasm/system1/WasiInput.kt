package io.github.charlietap.chasm.system1

public sealed interface WasiInput {

    public data object Closed : WasiInput

    public data object Inherited : WasiInput

    public data class Pipe(public val pipe: WasiPipe) : WasiInput
}
