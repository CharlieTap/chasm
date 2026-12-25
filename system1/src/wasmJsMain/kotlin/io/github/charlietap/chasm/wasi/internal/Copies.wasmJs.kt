package io.github.charlietap.chasm.wasi.internal

import kotlin.js.js

private const val WORD_MASK = Int.SIZE_BYTES - 1

internal actual fun copyOut(
    bytes: Uint8Array,
    words: Int32Array,
    view: DataView,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
) {

    val wordBytes = length and WORD_MASK.inv()
    var index = 0
    if (pointer and WORD_MASK == 0) {
        var word = pointer ushr 2
        while (index < wordBytes) {
            putWord(destination, offset + index, wordAt(words, word))
            word++
            index += Int.SIZE_BYTES
        }
    } else {
        while (index < wordBytes) {
            putWord(destination, offset + index, view.getInt32(pointer + index, true))
            index += Int.SIZE_BYTES
        }
    }

    while (index < length) {
        destination[offset + index] = view.getInt8(pointer + index)
        index++
    }
}

internal actual fun copyIn(
    bytes: Uint8Array,
    words: Int32Array,
    view: DataView,
    pointer: Int,
    source: ByteArray,
    offset: Int,
    length: Int,
) {

    val wordBytes = length and WORD_MASK.inv()
    var index = 0
    if (pointer and WORD_MASK == 0) {
        var word = pointer ushr 2
        while (index < wordBytes) {
            setWordAt(words, word, getWord(source, offset + index))
            word++
            index += Int.SIZE_BYTES
        }
    } else {
        while (index < wordBytes) {
            view.setInt32(pointer + index, getWord(source, offset + index), true)
            index += Int.SIZE_BYTES
        }
    }

    while (index < length) {
        view.setInt8(pointer + index, source[offset + index])
        index++
    }
}

private fun wordAt(
    words: Int32Array,
    index: Int,
): Int = js("words[index]")

private fun setWordAt(
    words: Int32Array,
    index: Int,
    value: Int,
): Unit = js("{ words[index] = value; }")

private fun putWord(
    destination: ByteArray,
    index: Int,
    word: Int,
) {
    destination[index] = word.toByte()
    destination[index + 1] = (word ushr 8).toByte()
    destination[index + 2] = (word ushr 16).toByte()
    destination[index + 3] = (word ushr 24).toByte()
}

private fun getWord(
    source: ByteArray,
    index: Int,
): Int {
    return (source[index].toInt() and 0xFF) or
        ((source[index + 1].toInt() and 0xFF) shl 8) or
        ((source[index + 2].toInt() and 0xFF) shl 16) or
        ((source[index + 3].toInt() and 0xFF) shl 24)
}
