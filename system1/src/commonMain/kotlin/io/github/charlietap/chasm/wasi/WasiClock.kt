package io.github.charlietap.chasm.wasi

public fun interface WasiClock {

    public val resolution: Long
        get() {
            return 1
        }

    public fun nanoseconds(): Long
}
