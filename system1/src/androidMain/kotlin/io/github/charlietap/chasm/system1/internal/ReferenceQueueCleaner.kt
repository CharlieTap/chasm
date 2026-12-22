@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.chasm.system1.internal

import java.lang.ref.PhantomReference
import java.lang.ref.ReferenceQueue
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.thread

private const val THREAD_NAME = "chasm-system1-cleanup"

internal class ReferenceQueueCleaner {

    private val queue = ReferenceQueue<Any>()
    private val pending: MutableSet<PendingRelease> = Collections.newSetFromMap(ConcurrentHashMap())
    private val draining = AtomicBoolean(false)

    fun register(
        owner: Any,
        release: DescriptorRelease,
    ) {

        pending.add(PendingRelease(owner, queue, release))

        if (draining.compareAndSet(expectedValue = false, newValue = true)) {
            val _ = thread(isDaemon = true, name = THREAD_NAME) { drain() }
        }
    }

    private fun drain() {
        while (true) {
            val reference = queue.remove() as PendingRelease
            pending.remove(reference)
            reference.release.release()
        }
    }

    private class PendingRelease(
        owner: Any,
        queue: ReferenceQueue<Any>,
        val release: DescriptorRelease,
    ) : PhantomReference<Any>(owner, queue)
}
