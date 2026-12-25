package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

private val lengthGetter = arrayBufferLengthGetter()

internal class MemoryRefresher(
    private val caller: CallerMemory,
) {

    fun refresh(buffer: JsBuffer) {

        if (isShared(lengthGetter, buffer)) {
            throw GuestTrap("system1: shared guest memory is not supported")
        }

        val length = byteLength(buffer)
        if (length > Int.MAX_VALUE.toDouble()) {
            throw GuestTrap("system1: guest memory of 2 GiB or more is not supported")
        }

        caller.view = DataView(buffer)
        caller.bytes = Uint8Array(buffer)
        caller.words = Int32Array(buffer, 0, length.toInt() / Int.SIZE_BYTES)
        caller.size = length.toInt()
    }
}

private fun arrayBufferLengthGetter(): JsAny = js(
    "Object.getOwnPropertyDescriptor(ArrayBuffer.prototype, 'byteLength').get",
)

private fun isShared(
    lengthGetter: JsAny,
    buffer: JsBuffer,
): Boolean = js(
    "(function () { try { lengthGetter.call(buffer); return false; } catch (error) { return true; } })()",
)
