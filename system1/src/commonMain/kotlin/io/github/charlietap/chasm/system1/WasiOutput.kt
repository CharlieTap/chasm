package io.github.charlietap.chasm.system1

public sealed interface WasiOutput {

    public data object Discard : WasiOutput

    public data object Inherited : WasiOutput

    public data class Pipe(public val pipe: WasiPipe) : WasiOutput
}
