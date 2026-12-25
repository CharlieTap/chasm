package io.github.charlietap.chasm.system1

public fun interface WasiClock {

    public val resolution: Long
        get() {
            return 1
        }

    public fun nanoseconds(): Long
}
