package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.wasi.internal.host.s1_clock

private const val CLOCK_RESOLUTION = 1_000L
private const val REALTIME = 0
private const val MONOTONIC = 1

internal actual class SystemRealtimeClock : WasiClock {

    override val resolution: Long = CLOCK_RESOLUTION

    actual override fun nanoseconds(): Long {
        return s1_clock(REALTIME)
    }
}

internal actual class SystemMonotonicClock : WasiClock {

    override val resolution: Long = CLOCK_RESOLUTION

    actual override fun nanoseconds(): Long {
        return s1_clock(MONOTONIC)
    }
}
