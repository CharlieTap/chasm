package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.internal.WasiBinding
import io.github.charlietap.chasm.system1.internal.openBinding

public suspend fun wasi(config: WasiConfig = WasiConfig()): WasiResult<Wasi, PreopenError> {
    return when (val opened = openBinding(config)) {
        is WasiResult.Success -> WasiResult.Success(Wasi(opened.result))
        is WasiResult.Error -> opened
    }
}

public class Wasi internal constructor(
    internal val binding: WasiBinding,
) : AutoCloseable {

    public val exitCode: Int?
        get() {
            return binding.exitCode
        }

    public suspend fun sync(): WasiResult<Unit, SyncError> {
        return binding.sync()
    }

    override fun close() {
        binding.close()
    }
}
