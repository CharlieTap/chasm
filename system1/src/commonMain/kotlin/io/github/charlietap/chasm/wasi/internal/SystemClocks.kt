package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.wasi.WasiClock

internal expect class SystemRealtimeClock() : WasiClock {

    override fun nanoseconds(): Long
}

internal expect class SystemMonotonicClock() : WasiClock {

    override fun nanoseconds(): Long
}
