package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.imports
import io.github.charlietap.chasm.wasi.internal.JsPromise
import kotlin.js.JsAny
import kotlin.js.js

internal fun instance(
    bytes: ByteArray,
    wasi: Wasi,
): JsAny {

    lateinit var instance: JsAny
    instance = instance(bytes, wasi.imports { instance })

    return instance
}

internal fun instance(
    bytes: ByteArray,
    imports: JsAny,
): JsAny {
    return instantiate(compile(bytes.toHexString()), imports)
}

internal fun instantiates(
    bytes: ByteArray,
    imports: JsAny,
): Boolean {
    return instantiates(compile(bytes.toHexString()), imports)
}

private fun compile(hex: String): JsAny = js(
    """(function () {
    var bytes = new Uint8Array(hex.length / 2);
    for (var index = 0; index < bytes.length; index++) {
        bytes[index] = parseInt(hex.substr(index * 2, 2), 16);
    }
    return new WebAssembly.Module(bytes);
})()""",
)

private fun instantiate(
    compiled: JsAny,
    imports: JsAny,
): JsAny = js("new WebAssembly.Instance(compiled, imports)")

private fun instantiates(
    compiled: JsAny,
    imports: JsAny,
): Boolean = js(
    """(function () {
    try {
        new WebAssembly.Instance(compiled, imports);
        return true;
    } catch (error) {
        return false;
    }
})()""",
)

internal fun instanceWithMemory(pages: Int): JsAny = js(
    "({ exports: { memory: new WebAssembly.Memory({ initial: pages }) } })",
)

internal fun instanceWithSharedMemory(): JsAny = js(
    "({ exports: { memory: new WebAssembly.Memory({ initial: 1, maximum: 2, shared: true }) } })",
)

internal fun instanceWithResizableMemory(): JsAny = js(
    """({ exports: { memory: Object.create(WebAssembly.Memory.prototype, {
    buffer: { value: new ArrayBuffer(65536, { maxByteLength: 131072 }) }
}) } })""",
)

internal fun instanceWithoutMemory(): JsAny = js("({ exports: {} })")

internal fun growMemory(instance: JsAny): Unit = js("{ instance.exports.memory.grow(1); }")

internal fun growMemoryInPlace(instance: JsAny): Unit = js("{ instance.exports.memory.buffer.resize(131072); }")

internal fun memoryWord(
    instance: JsAny,
    pointer: Int,
): Int = js("new DataView(instance.exports.memory.buffer).getInt32(pointer, true)")

internal fun memoryText(
    instance: JsAny,
    pointer: Int,
    length: Int,
): String = js("new TextDecoder().decode(new Uint8Array(instance.exports.memory.buffer, pointer, length))")

internal fun writeMemoryWord(
    instance: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ new DataView(instance.exports.memory.buffer).setInt32(pointer, value, true); }")

internal fun callExport(
    instance: JsAny,
    name: String,
): Int = js("instance.exports[name]()")

internal fun exportTraps(
    instance: JsAny,
    name: String,
): Boolean = js(
    """(function () {
    try {
        instance.exports[name]();
        return false;
    } catch (error) {
        return error instanceof WebAssembly.RuntimeError;
    }
})()""",
)

internal fun importTraps(
    imports: JsAny,
    name: String,
): Boolean = js(
    """(function () {
    try {
        imports.wasi_snapshot_preview1[name]();
        return false;
    } catch (error) {
        return error instanceof WebAssembly.RuntimeError;
    }
})()""",
)

internal fun callImport(
    imports: JsAny,
    name: String,
    first: Int,
    second: Int,
): Int = js("imports.wasi_snapshot_preview1[name](first, second)")

internal fun callImport(
    imports: JsAny,
    name: String,
    first: Int,
    second: Int,
    third: Int,
    fourth: Int,
): Int = js("imports.wasi_snapshot_preview1[name](first, second, third, fourth)")

internal fun createFile(
    imports: JsAny,
    pathPointer: Int,
    pathLength: Int,
    resultPointer: Int,
): Int = js(
    "imports.wasi_snapshot_preview1.path_open(3, 0, pathPointer, pathLength, 1, BigInt(0x1FFFFFFF), BigInt(0), 0, resultPointer)",
)

internal fun clockReadTraps(imports: JsAny): Boolean = js(
    """(function () {
    try {
        imports.wasi_snapshot_preview1.clock_time_get(0, BigInt(0), 8);
        return false;
    } catch (error) {
        return error instanceof WebAssembly.RuntimeError;
    }
})()""",
)

internal fun hidingSharedArrayBuffer(call: () -> Unit): Unit = js(
    """{
    var constructor = globalThis.SharedArrayBuffer;
    globalThis.SharedArrayBuffer = undefined;
    try { call(); } finally { globalThis.SharedArrayBuffer = constructor; }
}""",
)

internal fun addImport(
    imports: JsAny,
    module: String,
    name: String,
    callee: (Int) -> Int,
): Unit = js("{ (imports[module] = imports[module] || {})[name] = callee; }")

internal fun startAgain(instance: JsAny): JsPromise = js(
    "WebAssembly.promising(instance.exports._start)().then(function () { return null; }, function (error) { return error; })",
)

internal inline fun <T> withoutWaiting(block: () -> T): T {

    hideWaiting()

    try {
        return block()
    } finally {
        showWaiting()
    }
}

internal fun hideWaiting(): Unit = js(
    """{
    WebAssembly.hiddenSuspending = WebAssembly.Suspending;
    WebAssembly.Suspending = undefined;
}""",
)

internal fun showWaiting(): Unit = js("{ WebAssembly.Suspending = WebAssembly.hiddenSuspending; }")

internal fun overflowStack(
    instance: JsAny,
    framesAbove: Int,
): Unit = js(
    """{
    function descend(frames) {
        if (frames > 0) {
            return descend(frames - 1) + 1;
        }
        try {
            return instance.exports.overflow();
        } catch (error) {
            return 0;
        }
    }
    descend(framesAbove);
}""",
)
