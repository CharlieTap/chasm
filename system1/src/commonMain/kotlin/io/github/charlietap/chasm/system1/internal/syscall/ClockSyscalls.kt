package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.internal.ClockId
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.holds

internal class ClockSyscalls(
    private val session: Session,
    private val realtime: WasiClock,
    private val monotonic: WasiClock,
) {

    fun time(
        id: Int,
        resultPointer: Int,
    ): Errno {
        return report(id, resultPointer) { clock -> clock.nanoseconds() }
    }

    fun resolution(
        id: Int,
        resultPointer: Int,
    ): Errno {
        return report(id, resultPointer) { clock -> clock.resolution }
    }

    private inline fun report(
        id: Int,
        resultPointer: Int,
        read: (WasiClock) -> Long,
    ): Errno {

        val clock = when (id) {
            ClockId.REALTIME -> realtime
            ClockId.MONOTONIC -> monotonic
            else -> return Errno.INVAL
        }
        if (!session.memory.holds(resultPointer, Long.SIZE_BYTES)) {
            return Errno.FAULT
        }

        session.memory.writeLong(resultPointer, read(clock))

        return Errno.SUCCESS
    }
}
