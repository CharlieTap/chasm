package io.github.charlietap.chasm.wasi.internal

internal object OpenFlags {
    const val CREATE = 1 shl 0
    const val DIRECTORY = 1 shl 1
    const val EXCLUSIVE = 1 shl 2
    const val TRUNCATE = 1 shl 3
}

internal object DescriptorFlags {
    const val APPEND = 1 shl 0
    const val DATA_SYNC = 1 shl 1
    const val NONBLOCKING = 1 shl 2
    const val READ_SYNC = 1 shl 3
    const val SYNC = 1 shl 4
    const val ALL = APPEND or DATA_SYNC or NONBLOCKING or READ_SYNC or SYNC
}

internal object TimestampFlags {
    const val ACCESS_TIME = 1 shl 0
    const val ACCESS_TIME_NOW = 1 shl 1
    const val MODIFICATION_TIME = 1 shl 2
    const val MODIFICATION_TIME_NOW = 1 shl 3
}

internal object SeekOrigin {
    const val START = 0
    const val CURRENT = 1
    const val END = 2
}
