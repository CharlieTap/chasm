package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiResult
import io.github.charlietap.chasm.system1.wasi

internal suspend fun openWasi(config: WasiConfig): Wasi {
    return when (val opened = wasi(config)) {
        is WasiResult.Success -> opened.result
        is WasiResult.Error -> error("Failed to set up WASI: ${opened.error.message}")
    }
}
