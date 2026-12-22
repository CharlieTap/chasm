package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.wasi.WasiClock
import io.github.charlietap.chasm.wasi.WasiInput
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.WasiPreopen
import io.github.charlietap.chasm.wasi.internal.SystemMonotonicClock
import io.github.charlietap.chasm.wasi.internal.SystemRandom
import io.github.charlietap.chasm.wasi.internal.SystemRealtimeClock
import kotlin.random.Random

public data class WasiConfig(
    public val arguments: List<String> = emptyList(),
    public val environment: Map<String, String> = emptyMap(),
    public val preopens: List<WasiPreopen> = emptyList(),
    public val stdin: WasiInput = WasiInput.Closed,
    public val stdout: WasiOutput = WasiOutput.Discard,
    public val stderr: WasiOutput = WasiOutput.Discard,
    public val realtime: WasiClock = SystemRealtimeClock(),
    public val monotonic: WasiClock = SystemMonotonicClock(),
    public val random: Random = SystemRandom(),
)
