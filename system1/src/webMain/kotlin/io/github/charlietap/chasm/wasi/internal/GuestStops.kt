package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal fun trapFunction(): JsAny = js(
    """new WebAssembly.Instance(new WebAssembly.Module(new Uint8Array([
    0, 97, 115, 109, 1, 0, 0, 0, 1, 4, 1, 96, 0, 0, 3, 2, 1, 0, 7, 8, 1, 4, 116, 114, 97, 112, 0, 0, 10, 5, 1, 3,
    0, 0, 11]))).exports.trap""",
)

internal fun exitFunction(record: (Int) -> Unit): JsAny = js(
    """new WebAssembly.Instance(new WebAssembly.Module(new Uint8Array([
    0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 1, 127, 0, 2, 15, 1, 4, 104, 111, 115, 116, 6, 114, 101, 99, 111,
    114, 100, 0, 0, 3, 2, 1, 0, 7, 13, 1, 9, 112, 114, 111, 99, 95, 101, 120, 105, 116, 0, 1, 10, 9, 1, 7, 0, 32,
    0, 16, 0, 0, 11])), { host: { record: record } }).exports.proc_exit""",
)
