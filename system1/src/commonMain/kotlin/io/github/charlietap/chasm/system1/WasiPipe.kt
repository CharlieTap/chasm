@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.wasi.internal.ByteQueue
import io.github.charlietap.chasm.wasi.internal.Signal
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

public class WasiPipe(capacity: Int = 65536) {

    private val queue = ByteQueue(capacity)
    private val hostRole = AtomicReference(HostRole.Unassigned)
    private val hostCallInProgress = AtomicBoolean(false)
    private val owner = AtomicReference<Any?>(null)
    private var openGuestEnds = 0

    @Volatile
    private var hostClosing = false

    @Volatile
    internal var hostClosed = false
        private set

    @Volatile
    internal var guestClosed = false
        private set

    private val bytesAdded = Signal()
    private val spaceFreed = Signal()

    internal val pendingBytes: Long
        get() {
            return queue.size
        }

    internal val freeSpace: Long
        get() {
            return queue.freeSpace
        }

    private val endedForHost: Boolean
        get() {
            return guestClosed || hostClosing
        }

    private val endedForGuest: Boolean
        get() {
            return guestClosed || hostClosed
        }

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    public suspend fun read(
        destination: ByteArray,
        offset: Int = 0,
        length: Int = destination.size - offset,
    ): Int {

        checkRange(destination, offset, length)
        claimHostRole(HostRole.Reader)

        exclusiveHostCall {

            var count = readPending(destination, offset, length)
            while (count == 0 && length > 0) {
                bytesAdded.awaitUnless { endedForHost || pendingBytes > 0 }
                count = readPending(destination, offset, length)
            }

            return count
        }
    }

    public fun tryRead(
        destination: ByteArray,
        offset: Int = 0,
        length: Int = destination.size - offset,
    ): Int {

        checkRange(destination, offset, length)
        claimHostRole(HostRole.Reader)

        exclusiveHostCall {
            return readPending(destination, offset, length)
        }
    }

    public suspend fun write(
        source: ByteArray,
        offset: Int = 0,
        length: Int = source.size - offset,
    ): Int {

        checkRange(source, offset, length)
        claimHostRole(HostRole.Writer)

        exclusiveHostCall {

            var written = 0
            while (written < length && !endedForHost) {

                val from = offset + written
                val count = putBytes(length - written) { bytes, start, size, done ->
                    source.copyInto(bytes, start, from + done, from + done + size)
                }

                written += count
                if (count == 0) {
                    spaceFreed.awaitUnless { endedForHost || freeSpace > 0 }
                }
            }

            return written
        }
    }

    public fun close() {
        hostClosing = true
        wakeBothEnds()
        if (!hostCallInProgress.load()) {
            publishHostClosed()
        }
    }

    internal fun attachGuestReader(owner: Any) {
        attachGuestEnd(owner, HostRole.Writer)
    }

    internal fun attachGuestWriter(owner: Any) {
        attachGuestEnd(owner, HostRole.Reader)
    }

    internal fun closeGuestEnd() {
        openGuestEnds--
        if (openGuestEnds == 0) {
            guestClosed = true
            wakeBothEnds()
        }
    }

    internal suspend fun awaitBytes() {
        bytesAdded.awaitUnless { endedForGuest || pendingBytes > 0 }
    }

    internal suspend fun awaitSpace() {
        spaceFreed.awaitUnless { endedForGuest || freeSpace > 0 }
    }

    internal inline fun takeBytes(
        limit: Int,
        consume: (bytes: ByteArray, start: Int, size: Int, done: Int) -> Unit,
    ): Int {

        val count = queue.remove(limit, consume)
        if (count > 0) {
            spaceFreed.send()
        }

        return count
    }

    internal inline fun putBytes(
        limit: Int,
        produce: (bytes: ByteArray, start: Int, size: Int, done: Int) -> Unit,
    ): Int {

        val count = queue.add(limit, produce)
        if (count > 0) {
            bytesAdded.send()
        }

        return count
    }

    private fun readPending(
        destination: ByteArray,
        offset: Int,
        length: Int,
    ): Int {

        val ended = endedForHost
        val count = takeBytes(length) { bytes, start, size, done ->
            bytes.copyInto(destination, offset + done, start, start + size)
        }

        return if (count == 0 && ended && length > 0) -1 else count
    }

    private fun attachGuestEnd(
        owner: Any,
        role: HostRole,
    ) {
        claimHostRole(role)
        check(this.owner.compareAndSet(null, owner) || this.owner.load() === owner) {
            "this pipe already belongs to another Wasi"
        }
        openGuestEnds++
    }

    private fun claimHostRole(role: HostRole) {
        if (!hostRole.compareAndSet(HostRole.Unassigned, role)) {
            check(hostRole.load() == role) { "this pipe is already used in the other direction" }
        }
    }

    private inline fun <T> exclusiveHostCall(operation: () -> T): T {
        check(hostCallInProgress.compareAndSet(expectedValue = false, newValue = true)) {
            "another call is running on the host's end of this pipe"
        }
        try {
            return operation()
        } finally {
            hostCallInProgress.store(false)
            if (hostClosing) {
                publishHostClosed()
            }
        }
    }

    private fun publishHostClosed() {
        hostClosed = true
        wakeBothEnds()
    }

    private fun checkRange(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) {
        require(offset >= 0 && length >= 0 && length <= bytes.size - offset) {
            "offset $offset and length $length reach outside an array of ${bytes.size} bytes"
        }
    }

    private fun wakeBothEnds() {
        bytesAdded.send()
        spaceFreed.send()
    }

    private enum class HostRole {
        Unassigned,
        Reader,
        Writer,
    }
}
