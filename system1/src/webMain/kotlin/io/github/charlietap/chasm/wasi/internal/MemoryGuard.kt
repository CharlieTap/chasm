package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal external interface MemoryGuard : JsAny

internal fun newMemoryGuard(
    findInstance: () -> JsAny,
    refresh: (JsBuffer) -> Unit,
    recordFailure: (failure: JsAny?, entered: Boolean) -> Unit,
    trap: JsAny,
): MemoryGuard = js(
    """({
    memory: null,
    buffer: null,
    length: 0,
    entering: false,
    failure: null,
    findMemory: function () {
        var instance = null;
        try {
            instance = findInstance();
        } catch (error) {
            instance = null;
        }
        if (!instance || !instance.exports) {
            throw new Error('system1: a WASI call was made before the instance could be found');
        }
        var memory = instance.exports.memory;
        this.memory = memory instanceof WebAssembly.Memory ? memory : null;
        return this.memory;
    },
    check: function () {
        var memory = this.memory;
        if (memory === null) {
            if (this.failure !== null) {
                this.record();
            }
            this.entering = true;
            memory = this.findMemory();
            this.entering = false;
            if (memory === null) {
                return;
            }
        }
        var buffer = memory.buffer;
        if (buffer !== this.buffer || buffer.byteLength !== this.length) {
            this.entering = true;
            refresh(buffer);
            this.entering = false;
            this.buffer = buffer;
            this.length = buffer.byteLength;
        }
    },
    record: function () {
        try {
            recordFailure(this.failure, !this.entering);
            this.failure = null;
            this.entering = false;
        } catch (outOfStack) {
            return;
        }
    },
    stop: function () {
        this.record();
        trap();
    }
})""",
)

internal fun refreshIfChanged(guard: MemoryGuard): Unit = js("{ guard.check(); }")
