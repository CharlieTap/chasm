package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.wasi.internal.storage.StorageException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.JsAny
import kotlin.js.js

internal external interface JsPromise : JsAny

internal external interface JsSignal : JsAny {

    val promise: JsPromise

    fun resolve()
}

internal fun newSignal(): JsSignal = js(
    """(function () {
    var signal = {};
    signal.promise = new Promise(function (resolve) {
        signal.resolve = resolve;
    });
    return signal;
})()""",
)

internal suspend fun JsPromise.await(): JsAny? {
    return suspendCancellableCoroutine { continuation ->
        whenSettled(
            promise = this,
            resolved = { value -> continuation.resume(value) },
            rejected = { name, message -> continuation.resumeWithException(StorageException(name, message)) },
        )
    }
}

private fun whenSettled(
    promise: JsPromise,
    resolved: (JsAny?) -> Unit,
    rejected: (String, String) -> Unit,
): Unit = js(
    """{
    promise.then(resolved, function (error) {
        rejected(String(error && error.name), String(error && error.message || error));
    });
}""",
)
