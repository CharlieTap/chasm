package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.WasiClock

internal expect class SystemRealtimeClock() : WasiClock {

    override fun nanoseconds(): Long
}

internal expect class SystemMonotonicClock() : WasiClock {

    override fun nanoseconds(): Long
}
