package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.system1.SyncError
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiResult

internal expect class WasiBinding {

    val exitCode: Int?

    suspend fun sync(): WasiResult<Unit, SyncError>

    fun close()
}

internal expect suspend fun openBinding(config: WasiConfig): WasiResult<WasiBinding, PreopenError>
