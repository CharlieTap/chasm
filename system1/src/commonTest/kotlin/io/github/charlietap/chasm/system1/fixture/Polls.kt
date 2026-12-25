package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.internal.ClockId
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.EventLayout
import io.github.charlietap.chasm.system1.internal.EventType
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.SubscriptionLayout
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.system1.internal.syscall.PollSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.Subscriptions
import io.github.charlietap.chasm.wasi.internal.Errno

internal data class Event(
    val userData: Long,
    val errno: Errno,
    val type: Int,
    val byteCount: Long,
    val flags: Int,
)

internal fun event(
    userData: Long,
    errno: Errno = Errno.SUCCESS,
    type: Int = EventType.CLOCK,
    byteCount: Long = 0,
    flags: Int = 0,
): Event {
    return Event(userData, errno, type, byteCount, flags)
}

internal fun pollSyscalls(
    session: Session,
    table: DescriptorTable,
    monotonic: WasiClock = WasiClock { 0 },
): PollSyscalls {
    return PollSyscalls(session, table, Waiter(session), Subscriptions(realtime = { 0 }, monotonic = monotonic))
}

internal fun Session.event(pointer: Int): Event {

    val status = memory.readInt(pointer + EventLayout.ERRNO)

    return Event(
        userData = memory.readLong(pointer + EventLayout.USER_DATA),
        errno = Errno.entries[status and 0xFFFF],
        type = status shr 16 and 0xFF,
        byteCount = memory.readLong(pointer + EventLayout.BYTE_COUNT),
        flags = memory.readInt(pointer + EventLayout.FLAGS) and 0xFFFF,
    )
}

internal fun Session.subscribe(
    pointer: Int,
    type: Int,
    fd: Int,
) {
    memory.writeLong(pointer + SubscriptionLayout.USER_DATA, pointer.toLong())
    memory.writeInt(pointer + SubscriptionLayout.TAG, type)
    memory.writeInt(pointer + SubscriptionLayout.DESCRIPTOR, fd)
}

internal fun Session.subscribeToClock(
    pointer: Int,
    id: Int = ClockId.MONOTONIC,
    timeout: Long,
    flags: Int = 0,
) {
    subscribe(pointer, EventType.CLOCK, id)
    memory.writeLong(pointer + SubscriptionLayout.TIMEOUT, timeout)
    memory.writeInt(pointer + SubscriptionLayout.CLOCK_FLAGS, flags)
}
