package io.github.charlietap.chasm.system1.internal

import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext

internal class WouldWait(
    val awaitChange: suspend CoroutineScope.() -> Unit,
) : Exception()

internal actual fun runBlockingToCompletion(
    context: CoroutineContext,
    block: suspend CoroutineScope.() -> Unit,
): Boolean {
    throw WouldWait(block)
}
