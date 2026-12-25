package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal external interface WaitFlag : JsAny

internal fun newWaitFlag(): WaitFlag = js("new WebAssembly.Global({ value: 'i32', mutable: true }, 0)")

internal fun browserCanWait(): Boolean = js(
    "typeof WebAssembly.Suspending === 'function' && typeof WebAssembly.promising === 'function'",
)

internal fun fourArgumentWaitSwitch(): JsAny = js(
    """new WebAssembly.Module(new Uint8Array([
    0, 97, 115, 109, 1, 0, 0, 0, 1, 9, 1, 96, 4, 127, 127, 127, 127, 1, 127, 2, 60, 4, 4, 104, 111, 115, 116,
    5, 112, 108, 97, 105, 110, 0, 0, 4, 104, 111, 115, 116, 7, 97, 116, 116, 101, 109, 112, 116, 0, 0, 4, 104,
    111, 115, 116, 7, 119, 97, 105, 116, 105, 110, 103, 0, 0, 4, 104, 111, 115, 116, 7, 109, 97, 121, 87, 97,
    105, 116, 3, 127, 1, 3, 2, 1, 0, 7, 8, 1, 4, 99, 97, 108, 108, 0, 3, 10, 65, 1, 63, 1, 1, 127, 35, 0, 4,
    127, 32, 0, 32, 1, 32, 2, 32, 3, 16, 1, 33, 4, 32, 4, 65, 127, 70, 4, 64, 32, 0, 32, 1, 32, 2, 32, 3, 16,
    2, 33, 4, 11, 32, 4, 65, 0, 72, 4, 64, 0, 11, 32, 4, 5, 32, 0, 32, 1, 32, 2, 32, 3, 16, 0, 11, 11]))""",
)

internal fun oneArgumentWaitSwitch(): JsAny = js(
    """new WebAssembly.Module(new Uint8Array([
    0, 97, 115, 109, 1, 0, 0, 0, 1, 6, 1, 96, 1, 127, 1, 127, 2, 60, 4, 4, 104, 111, 115, 116, 5, 112, 108,
    97, 105, 110, 0, 0, 4, 104, 111, 115, 116, 7, 97, 116, 116, 101, 109, 112, 116, 0, 0, 4, 104, 111, 115,
    116, 7, 119, 97, 105, 116, 105, 110, 103, 0, 0, 4, 104, 111, 115, 116, 7, 109, 97, 121, 87, 97, 105, 116,
    3, 127, 1, 3, 2, 1, 0, 7, 8, 1, 4, 99, 97, 108, 108, 0, 3, 10, 47, 1, 45, 1, 1, 127, 35, 0, 4, 127, 32, 0,
    16, 1, 33, 1, 32, 1, 65, 127, 70, 4, 64, 32, 0, 16, 2, 33, 1, 11, 32, 1, 65, 0, 72, 4, 64, 0, 11, 32, 1,
    5, 32, 0, 16, 0, 11, 11]))""",
)

internal fun registerWaitSwitch(
    target: ImportObject,
    guard: MemoryGuard,
    mayWait: WaitFlag,
    name: String,
    waitSwitch: JsAny,
    call: (Int, Int, Int, Int, Boolean) -> Int,
    startWaiting: () -> JsPromise,
    resume: () -> Boolean,
): Unit = js(
    """{
    var WAIT = -1;
    var TRAP = -2;
    function attempt(a, b, c, d, resumed) {
        try {
            guard.check();
            return call(a, b, c, d, resumed);
        } catch (error) {
            guard.failure = error;
            guard.memory = null;
            guard.record();
            return TRAP;
        }
    }
    function firstAttempt(a, b, c, d) {
        return attempt(a, b, c, d, false);
    }
    function waitAndRetry(a, b, c, d) {
        mayWait.value = 0;
        return startWaiting().then(function () {
            if (!resume()) {
                return TRAP;
            }
            mayWait.value = 1;
            var result = attempt(a, b, c, d, true);
            return result === WAIT ? waitAndRetry(a, b, c, d) : result;
        });
    }
    target[name] = new WebAssembly.Instance(waitSwitch, {
        host: {
            plain: target[name],
            attempt: firstAttempt,
            waiting: new WebAssembly.Suspending(waitAndRetry),
            mayWait: mayWait
        }
    }).exports.call;
}""",
)
