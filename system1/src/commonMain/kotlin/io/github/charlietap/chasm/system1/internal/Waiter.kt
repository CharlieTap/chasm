package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.Pollable
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal class Waiter(
    private val session: Session,
) {

    fun await(block: suspend CoroutineScope.() -> Unit) {

        val completed = runBlockingToCompletion(session.job ?: EmptyCoroutineContext, block)
        if (!completed) {
            session.terminate(Termination.Cancelled)
        }

        session.attachMemory()
    }

    inline fun completeWhenReady(
        entry: DescriptorEntry,
        attempt: () -> Completion,
    ): Completion {

        var completion = attempt()
        val pollable = entry.descriptor as? Pollable
        if (pollable == null || entry.flags and DescriptorFlags.NONBLOCKING != 0) {
            return completion
        }

        while (completion == Completion(Errno.AGAIN)) {
            await { pollable.awaitChange() }
            completion = attempt()
        }

        return completion
    }
}

internal expect fun runBlockingToCompletion(
    context: CoroutineContext,
    block: suspend CoroutineScope.() -> Unit,
): Boolean
