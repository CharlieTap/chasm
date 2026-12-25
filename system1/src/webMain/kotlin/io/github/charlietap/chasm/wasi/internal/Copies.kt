package io.github.charlietap.chasm.wasi.internal

internal expect fun copyOut(
    bytes: Uint8Array,
    words: Int32Array,
    view: DataView,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
)

internal expect fun copyIn(
    bytes: Uint8Array,
    words: Int32Array,
    view: DataView,
    pointer: Int,
    source: ByteArray,
    offset: Int,
    length: Int,
)
