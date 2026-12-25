package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.internal.ClockFlags
import io.github.charlietap.chasm.system1.internal.ClockId
import io.github.charlietap.chasm.system1.internal.EventType
import io.github.charlietap.chasm.system1.internal.SubscriptionLayout
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.GuestMemory

private const val NEVER = Long.MAX_VALUE
private const val MAX_SUBSCRIPTIONS = 65536

internal class Subscriptions(
    private val realtime: WasiClock,
    private val monotonic: WasiClock,
) {

    private val subscriptions = ArrayList<Subscription>()

    var count: Int = 0
        private set

    operator fun get(index: Int): Subscription {
        return subscriptions[index]
    }

    fun load(
        memory: GuestMemory,
        pointer: Int,
        count: Int,
    ): Errno {

        if (count > MAX_SUBSCRIPTIONS) {
            return Errno.INVAL
        }

        while (subscriptions.size < count) {
            subscriptions.add(Subscription())
        }

        for (index in 0 until count) {
            val loaded = loadSubscription(memory, pointer + index * SubscriptionLayout.SIZE, subscriptions[index])
            if (loaded != Errno.SUCCESS) {
                return loaded
            }
        }

        this.count = count

        return Errno.SUCCESS
    }

    fun nearestDelay(): Long {

        var nearest = NEVER
        for (index in 0 until count) {
            nearest = minOf(nearest, subscriptions[index].delay)
        }

        return nearest
    }

    private fun loadSubscription(
        memory: GuestMemory,
        pointer: Int,
        subscription: Subscription,
    ): Errno {

        subscription.userData = memory.readLong(pointer + SubscriptionLayout.USER_DATA)
        subscription.type = memory.readInt(pointer + SubscriptionLayout.TAG) and 0xFF
        subscription.fd = memory.readInt(pointer + SubscriptionLayout.DESCRIPTOR)
        subscription.delay = when (subscription.type) {
            EventType.CLOCK -> {
                val clock = clockFor(memory.readInt(pointer + SubscriptionLayout.CLOCK_ID)) ?: return Errno.INVAL
                clockDelay(memory, pointer, clock)
            }
            EventType.READ, EventType.WRITE -> NEVER
            else -> return Errno.INVAL
        }

        return Errno.SUCCESS
    }

    private fun clockDelay(
        memory: GuestMemory,
        pointer: Int,
        clock: WasiClock,
    ): Long {

        val timeout = memory.readLong(pointer + SubscriptionLayout.TIMEOUT).toULong()
        val flags = memory.readInt(pointer + SubscriptionLayout.CLOCK_FLAGS)
        val absolute = flags and ClockFlags.ABSOLUTE_TIME != 0
        val now = if (absolute) clock.nanoseconds().toULong() else 0u

        return if (timeout > now) {
            minOf(timeout - now, NEVER.toULong()).toLong()
        } else {
            0
        }
    }

    private fun clockFor(id: Int): WasiClock? {
        return when (id) {
            ClockId.REALTIME -> realtime
            ClockId.MONOTONIC -> monotonic
            else -> null
        }
    }
}
