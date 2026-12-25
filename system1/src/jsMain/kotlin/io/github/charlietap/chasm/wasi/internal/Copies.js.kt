package io.github.charlietap.chasm.wasi.internal

internal actual fun copyOut(
    bytes: Uint8Array,
    words: Int32Array,
    view: DataView,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
) {
    destination.asDynamic().set(bytes.subarray(pointer, pointer + length), offset)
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
    bytes.asDynamic().set(source.asDynamic().subarray(offset, offset + length), pointer)
}
