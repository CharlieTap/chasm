package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.wasi.internal.SystemMonotonicClock
import io.github.charlietap.chasm.wasi.internal.SystemRealtimeClock

private class RefreshingClock(
    private val clock: WasiClock,
    private val session: Session,
) : WasiClock {

    override val resolution: Long
        get() {
            return refreshingMemory(session) { clock.resolution }
        }

    override fun nanoseconds(): Long {
        return refreshingMemory(session) { clock.nanoseconds() }
    }
}

internal fun refreshing(
    clock: WasiClock,
    session: Session,
): WasiClock {
    return when (clock) {
        is SystemRealtimeClock, is SystemMonotonicClock -> clock
        else -> RefreshingClock(clock, session)
    }
}
