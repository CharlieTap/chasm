package io.github.charlietap.chasm.wasi.internal

import kotlin.js.JsAny
import kotlin.js.js

internal external interface JsBuffer : JsAny

internal external class DataView(buffer: JsBuffer) : JsAny {

    fun getInt8(offset: Int): Byte

    fun getInt32(
        offset: Int,
        littleEndian: Boolean,
    ): Int

    fun setInt8(
        offset: Int,
        value: Byte,
    )

    fun setInt16(
        offset: Int,
        value: Short,
        littleEndian: Boolean,
    )

    fun setInt32(
        offset: Int,
        value: Int,
        littleEndian: Boolean,
    )
}

internal external class Uint8Array : JsAny {

    constructor(buffer: JsBuffer)
    constructor(length: Int)

    val buffer: JsBuffer
    val length: Int

    fun fill(
        value: Int,
        start: Int,
        end: Int,
    )

    fun set(
        source: Uint8Array,
        offset: Int,
    )

    fun subarray(
        start: Int,
        end: Int,
    ): Uint8Array
}

internal external class Int32Array(
    buffer: JsBuffer,
    byteOffset: Int,
    length: Int,
) : JsAny

internal fun emptyBuffer(): JsBuffer = js("new ArrayBuffer(0)")

internal fun byteLength(buffer: JsBuffer): Double = js("buffer.byteLength")
