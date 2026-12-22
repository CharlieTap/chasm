package io.github.charlietap.chasm.wasi.internal

internal enum class Filetype(
    val code: Byte,
) {
    UNKNOWN(0),
    BLOCK_DEVICE(1),
    CHARACTER_DEVICE(2),
    DIRECTORY(3),
    REGULAR_FILE(4),
    SOCKET_DATAGRAM(5),
    SOCKET_STREAM(6),
    SYMBOLIC_LINK(7),
}
