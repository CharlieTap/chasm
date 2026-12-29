package io.github.charlietap.chasm.bindgen

import kotlin.js.JsAny
import kotlin.js.js

internal actual fun getLong(
    values: JsAny,
    index: Int,
): Long = js("values[index]")

internal actual fun setLong(
    values: JsAny,
    index: Int,
    value: Long,
): Unit = js("{ values[index] = value; }")

internal actual fun getReference(
    values: JsAny,
    index: Int,
): Any? {
    return getAny(values, index)
}

@Suppress("UNCHECKED_CAST_TO_EXTERNAL_INTERFACE")
internal actual fun setReference(
    values: JsAny,
    index: Int,
    value: Any?,
) {
    setAny(values, index, value as JsAny?)
}

private fun getAny(
    values: JsAny,
    index: Int,
): JsAny? = js("values[index]")

private fun setAny(
    values: JsAny,
    index: Int,
    value: JsAny?,
): Unit = js("{ values[index] = value; }")

internal actual fun copyOut(
    view: JsAny,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
) {

    val wordBytes = length and WORD_MASK.inv()
    var index = 0
    while (index < wordBytes) {
        val word = getWord(view, pointer + index)
        destination[offset + index] = word.toByte()
        destination[offset + index + 1] = (word ushr 8).toByte()
        destination[offset + index + 2] = (word ushr 16).toByte()
        destination[offset + index + 3] = (word ushr 24).toByte()
        index += Int.SIZE_BYTES
    }
    while (index < length) {
        destination[offset + index] = getByte(view, pointer + index).toByte()
        index++
    }
}

internal actual fun copyIn(
    view: JsAny,
    pointer: Int,
    source: ByteArray,
    offset: Int,
    length: Int,
) {

    val wordBytes = length and WORD_MASK.inv()
    var index = 0
    while (index < wordBytes) {
        val word = (source[offset + index].toInt() and 0xFF) or
            ((source[offset + index + 1].toInt() and 0xFF) shl 8) or
            ((source[offset + index + 2].toInt() and 0xFF) shl 16) or
            ((source[offset + index + 3].toInt() and 0xFF) shl 24)
        setWord(view, pointer + index, word)
        index += Int.SIZE_BYTES
    }
    while (index < length) {
        setByte(view, pointer + index, source[offset + index].toInt())
        index++
    }
}

private const val WORD_MASK = Int.SIZE_BYTES - 1

private fun getWord(
    view: JsAny,
    pointer: Int,
): Int = js("view.getInt32(pointer >>> 0, true)")

private fun getByte(
    view: JsAny,
    pointer: Int,
): Int = js("view.getInt8(pointer >>> 0)")

private fun setWord(
    view: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ view.setInt32(pointer >>> 0, value, true); }")

private fun setByte(
    view: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ view.setInt8(pointer >>> 0, value); }")
