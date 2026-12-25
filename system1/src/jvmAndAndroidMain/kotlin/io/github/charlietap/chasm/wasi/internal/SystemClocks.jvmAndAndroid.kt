package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.WasiClock

private const val NANOSECONDS_PER_MILLISECOND = 1_000_000L

internal actual class SystemRealtimeClock : WasiClock {

    override val resolution: Long = NANOSECONDS_PER_MILLISECOND

    actual override fun nanoseconds(): Long {
        return System.currentTimeMillis() * NANOSECONDS_PER_MILLISECOND
    }
}

internal actual class SystemMonotonicClock : WasiClock {

    actual override fun nanoseconds(): Long {
        return System.nanoTime()
    }
}
