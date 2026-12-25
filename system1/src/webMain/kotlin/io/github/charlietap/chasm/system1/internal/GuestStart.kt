package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.JsPromise
import io.github.charlietap.chasm.wasi.internal.WaitFlag
import kotlin.js.JsAny
import kotlin.js.js

internal fun exportsStart(instance: JsAny): Boolean = js("typeof instance.exports._start === 'function'")

internal fun runStart(instance: JsAny): JsAny? = js(
    "(function () { try { instance.exports._start(); return null; } catch (error) { return error; } })()",
)

internal fun runWaitingStart(
    instance: JsAny,
    mayWait: WaitFlag,
    leaveRun: () -> Unit,
): JsPromise = js(
    """(function () {
    function settle(failure) {
        mayWait.value = 0;
        leaveRun();
        return failure;
    }
    try {
        var start = WebAssembly.promising(instance.exports._start);
        mayWait.value = 1;
        return start().then(function () { return settle(null); }, settle);
    } catch (error) {
        return Promise.resolve(settle(error));
    }
})()""",
)

internal fun describe(error: JsAny): String = js("String(error && error.stack ? error.stack : error)")
