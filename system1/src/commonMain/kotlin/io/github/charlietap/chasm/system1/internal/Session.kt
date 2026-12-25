package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.CallerMemory
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.GuestTrap
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.Stat
import kotlinx.coroutines.Job
import kotlin.concurrent.Volatile

private const val MAX_IO_VECTORS = 1024

internal class Session(
    release: DescriptorRelease,
) {

    @Suppress("unused")
    private val cleanup = Cleanup(this, release)

    val memory = GuestMemory()
    val vectors = IoVectors()
    val stat = Stat()

    var started = false
    var job: Job? = null

    var termination: Termination? = null
        private set

    @Volatile
    var guestRunning = false

    var callInProgress = false
        private set

    var callerMemory: CallerMemory? = null
        private set

    fun beginCall(memory: CallerMemory?) {

        if (callInProgress) {
            throw GuestTrap("system1: a WASI call was made while another was in progress")
        }
        if (termination != null) {
            throw GuestTrap("system1: the guest has already exited")
        }
        if (job?.isActive == false) {
            terminate(Termination.Cancelled)
        }

        callInProgress = true
        callerMemory = memory
        attachMemory()
    }

    fun endCall() {
        callInProgress = false
    }

    fun attachMemory() {
        when (val caller = callerMemory) {
            null -> memory.detach()
            else -> memory.attach(caller)
        }
    }

    fun loadVectors(
        pointer: Int,
        count: Int,
    ): Errno {

        if (count !in 0..MAX_IO_VECTORS) {
            return Errno.INVAL
        }

        val loaded = vectors.load(memory, pointer, count)
        if (loaded == Errno.SUCCESS && vectors.byteCount > UInt.MAX_VALUE.toLong()) {
            return Errno.INVAL
        }

        return loaded
    }

    fun markCancelled() {
        if (termination == null) {
            termination = Termination.Cancelled
        }
    }

    fun terminate(termination: Termination): Nothing {
        this.termination = termination
        throw GuestTrap("system1: the guest was stopped")
    }
}
