package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.JsPromise
import io.github.charlietap.chasm.wasi.internal.newSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class GuestSuspension(
    private val session: Session,
    private val failures: CallFailures,
) {

    val isActive: Boolean
        get() {
            return awaitChange != null
        }

    private var scope: CoroutineScope? = null
    private var awaitChange: (suspend CoroutineScope.() -> Unit)? = null
    private var waiting: Job? = null

    fun enterRun(scope: CoroutineScope) {
        this.scope = scope
    }

    fun begin(awaitChange: suspend CoroutineScope.() -> Unit) {
        this.awaitChange = awaitChange
    }

    fun startWaiting(): JsPromise {

        val signal = newSignal()
        val job = checkNotNull(scope).launch(block = checkNotNull(awaitChange))
        waiting = job

        val _ = job.invokeOnCompletion { cause ->
            if (cause != null && waiting === job) {
                session.markCancelled()
            }
            signal.resolve()
        }

        return signal.promise
    }

    fun resume(): Boolean {

        if (!isActive) {
            return false
        }

        awaitChange = null
        waiting = null
        session.endCall()
        failures.forget()

        return true
    }

    fun cancel() {
        if (isActive) {
            session.markCancelled()
            waiting?.cancel()
        }
    }

    fun leaveRun() {

        val abandoned = waiting
        scope = null
        waiting = null

        if (isActive) {
            awaitChange = null
            abandoned?.cancel()
            session.endCall()
        }
    }
}
