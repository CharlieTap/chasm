package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.openPreopen

public sealed class WasiFileSystem {

    internal abstract fun open(
        preopen: PreopenDirectory,
        clock: WasiClock,
    ): Outcome<Directory>
}

internal data object PlatformFileSystem : WasiFileSystem() {

    override fun open(
        preopen: PreopenDirectory,
        clock: WasiClock,
    ): Outcome<Directory> {
        return openPreopen(preopen)
    }
}
