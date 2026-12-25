@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.EventFlags
import io.github.charlietap.chasm.system1.internal.EventLayout
import io.github.charlietap.chasm.system1.internal.EventType
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.SubscriptionLayout
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import io.github.charlietap.chasm.wasi.internal.descriptor.Pollable
import io.github.charlietap.chasm.wasi.internal.holds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

internal class PollSyscalls(
    private val session: Session,
    private val table: DescriptorTable,
    private val waiter: Waiter,
    private val subscriptions: Subscriptions,
) {

    private val waiting = LinkedHashSet<Pollable>()

    fun poll(
        subscriptionsPointer: Int,
        eventsPointer: Int,
        count: Int,
        resultPointer: Int,
    ): Errno {

        val memory = session.memory
        if (count == 0) {
            return Errno.INVAL
        }
        if (count.toUInt() > (memory.size / SubscriptionLayout.SIZE).toUInt()) {
            return Errno.FAULT
        }
        if (
            !memory.holds(subscriptionsPointer, count * SubscriptionLayout.SIZE) ||
            !memory.holds(eventsPointer, count * EventLayout.SIZE) ||
            !memory.holds(resultPointer, Int.SIZE_BYTES)
        ) {
            return Errno.FAULT
        }

        val loaded = subscriptions.load(memory, subscriptionsPointer, count)
        if (loaded != Errno.SUCCESS) {
            return loaded
        }

        val started = TimeSource.Monotonic.markNow()
        var events = writeReadyEvents(eventsPointer, started.elapsedNow().inWholeNanoseconds)
        while (events == 0) {
            awaitChange(subscriptions.nearestDelay() - started.elapsedNow().inWholeNanoseconds)
            events = writeReadyEvents(eventsPointer, started.elapsedNow().inWholeNanoseconds)
        }

        session.memory.writeInt(resultPointer, events)

        return Errno.SUCCESS
    }

    fun pollFrom(
        subscriptionsPointer: Int,
        eventsPointer: Int,
        count: Int,
        resultPointer: Int,
        started: TimeSource.Monotonic.ValueTimeMark,
        resumed: Boolean,
    ): Errno {

        val memory = session.memory
        if (count == 0) {
            return Errno.INVAL
        }
        if (count.toUInt() > (memory.size / SubscriptionLayout.SIZE).toUInt()) {
            return Errno.FAULT
        }
        if (
            !memory.holds(subscriptionsPointer, count * SubscriptionLayout.SIZE) ||
            !memory.holds(eventsPointer, count * EventLayout.SIZE) ||
            !memory.holds(resultPointer, Int.SIZE_BYTES)
        ) {
            return Errno.FAULT
        }

        if (!resumed) {
            val loaded = subscriptions.load(memory, subscriptionsPointer, count)
            if (loaded != Errno.SUCCESS) {
                return loaded
            }
        }

        var events = writeReadyEvents(eventsPointer, started.elapsedNow().inWholeNanoseconds)
        while (events == 0) {
            awaitChange(subscriptions.nearestDelay() - started.elapsedNow().inWholeNanoseconds)
            events = writeReadyEvents(eventsPointer, started.elapsedNow().inWholeNanoseconds)
        }

        session.memory.writeInt(resultPointer, events)

        return Errno.SUCCESS
    }

    private fun writeReadyEvents(
        eventsPointer: Int,
        elapsed: Long,
    ): Int {

        waiting.clear()

        var events = 0
        for (index in 0 until subscriptions.count) {

            val subscription = subscriptions[index]
            val pointer = eventsPointer + events * EventLayout.SIZE
            val written = when (subscription.type) {
                EventType.CLOCK -> writeClockEvent(pointer, subscription, elapsed)
                else -> writeDescriptorEvent(pointer, subscription)
            }

            if (written) {
                events++
            }
        }

        return events
    }

    private fun writeClockEvent(
        pointer: Int,
        subscription: Subscription,
        elapsed: Long,
    ): Boolean {

        if (subscription.delay > elapsed) {
            return false
        }

        writeEvent(pointer, subscription, Errno.SUCCESS)

        return true
    }

    private fun writeDescriptorEvent(
        pointer: Int,
        subscription: Subscription,
    ): Boolean {

        val reading = subscription.type == EventType.READ
        val entry = table[subscription.fd]
        val permitted = if (reading) entry?.canRead else entry?.canWrite
        if (entry == null || permitted != true) {
            writeEvent(pointer, subscription, Errno.BADF)
            return true
        }

        when (val descriptor = entry.descriptor) {
            is Pollable -> {

                val ready = if (reading) descriptor.readyToRead else descriptor.readyToWrite
                if (!ready) {
                    val _ = waiting.add(descriptor)
                    return false
                }

                val byteCount = if (reading) descriptor.readableBytes else descriptor.writableBytes
                val flags = if (descriptor.hangup) EventFlags.HANGUP else 0
                writeEvent(pointer, subscription, Errno.SUCCESS, byteCount, flags)
            }
            is File -> {
                writeEvent(pointer, subscription, Errno.SUCCESS)
            }
            else -> {
                writeEvent(pointer, subscription, Errno.NOTSUP)
            }
        }

        return true
    }

    private fun writeEvent(
        pointer: Int,
        subscription: Subscription,
        errno: Errno,
        byteCount: Long = 0,
        flags: Int = 0,
    ) {
        val memory = session.memory
        memory.writeLong(pointer + EventLayout.USER_DATA, subscription.userData)
        memory.writeShort(pointer + EventLayout.ERRNO, errno.code.toShort())
        memory.writeByte(pointer + EventLayout.TYPE, subscription.type.toByte())
        memory.writeLong(pointer + EventLayout.BYTE_COUNT, byteCount)
        memory.writeShort(pointer + EventLayout.FLAGS, flags.toShort())
    }

    private fun awaitChange(remaining: Long) {
        waiter.await {

            val changes = waiting.map { pollable -> async { pollable.awaitChange() } }
            select {
                changes.forEach { change -> change.onAwait { } }
                onTimeout(remaining.coerceAtLeast(0).nanoseconds) { }
            }

            coroutineContext.cancelChildren()
        }
    }
}
