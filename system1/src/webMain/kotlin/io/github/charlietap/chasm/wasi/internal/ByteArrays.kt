package io.github.charlietap.chasm.wasi.internal

internal fun ByteArray.toUint8Array(): Uint8Array {

    val bytes = Uint8Array(size)
    copyIn(bytes, Int32Array(bytes.buffer, 0, size / Int.SIZE_BYTES), DataView(bytes.buffer), 0, this, 0, size)

    return bytes
}

internal fun Uint8Array.toByteArray(size: Int): ByteArray {

    val destination = ByteArray(size)
    copyOut(this, Int32Array(buffer, 0, size / Int.SIZE_BYTES), DataView(buffer), 0, destination, 0, size)

    return destination
}
