package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.WasiClock
import kotlin.js.js

private const val NANOSECONDS_PER_MILLISECOND = 1_000_000L
private const val ISOLATED_RESOLUTION_NANOSECONDS = 5_000L
private const val UNISOLATED_RESOLUTION_NANOSECONDS = 100_000L

internal actual class SystemRealtimeClock : WasiClock {

    override val resolution: Long = NANOSECONDS_PER_MILLISECOND

    actual override fun nanoseconds(): Long {
        return dateNow().toLong() * NANOSECONDS_PER_MILLISECOND
    }
}

internal actual class SystemMonotonicClock : WasiClock {

    override val resolution: Long = if (isCrossOriginIsolated()) ISOLATED_RESOLUTION_NANOSECONDS else UNISOLATED_RESOLUTION_NANOSECONDS

    actual override fun nanoseconds(): Long {
        return (performanceNow() * NANOSECONDS_PER_MILLISECOND).toLong()
    }
}

private fun dateNow(): Double = js("Date.now()")

private fun performanceNow(): Double = js("performance.now()")

private fun isCrossOriginIsolated(): Boolean = js("typeof crossOriginIsolated === 'boolean' && crossOriginIsolated")
