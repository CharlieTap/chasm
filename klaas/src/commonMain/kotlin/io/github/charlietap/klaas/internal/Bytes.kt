package io.github.charlietap.klaas.internal

internal const val MAX_UNSIGNED_SHORT = 65535

internal fun switchPadding(site: Int): Int {
    return (4 - ((site + 1) and 3)) and 3
}

internal fun putU16(
    bytes: ByteArray,
    offset: Int,
    value: Int,
) {
    bytes[offset] = (value ushr 8).toByte()
    bytes[offset + 1] = value.toByte()
}

internal fun putU32(
    bytes: ByteArray,
    offset: Int,
    value: Int,
) {
    bytes[offset] = (value ushr 24).toByte()
    bytes[offset + 1] = (value ushr 16).toByte()
    bytes[offset + 2] = (value ushr 8).toByte()
    bytes[offset + 3] = value.toByte()
}

internal fun getU16(
    bytes: ByteArray,
    offset: Int,
): Int {
    return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
}
