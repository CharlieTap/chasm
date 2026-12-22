package io.github.charlietap.chasm.system1.internal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext

internal actual fun runBlockingToCompletion(
    context: CoroutineContext,
    block: suspend CoroutineScope.() -> Unit,
): Boolean {
    return try {
        runBlocking(context, block)
        true
    } catch (_: CancellationException) {
        false
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }
}
