package io.github.charlietap.chasm.wasi.internal

import kotlinx.coroutines.channels.Channel
import kotlin.concurrent.Volatile

internal class Signal {

    private val channel = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var awaited = false

    fun send() {
        if (awaited) {
            channel.trySend(Unit)
        }
    }

    suspend inline fun awaitUnless(ready: () -> Boolean) {
        awaited = true
        try {
            if (!ready()) {
                channel.receive()
            }
        } finally {
            awaited = false
        }
    }
}
