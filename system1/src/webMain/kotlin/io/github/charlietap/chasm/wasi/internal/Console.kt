package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal external interface TextDecoder : JsAny

internal fun consoleLog(line: String): Unit = js("{ console.log(line); }")

internal fun consoleError(line: String): Unit = js("{ console.error(line); }")

internal fun newTextDecoder(): TextDecoder = js("new TextDecoder('utf-8')")

internal fun decode(
    decoder: TextDecoder,
    bytes: Uint8Array,
): String = js("decoder.decode(bytes.buffer.resizable ? bytes.slice() : bytes, { stream: true })")

internal fun flush(decoder: TextDecoder): String = js("decoder.decode()")
