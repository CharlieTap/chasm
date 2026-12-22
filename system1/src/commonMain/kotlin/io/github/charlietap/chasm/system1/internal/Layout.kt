package io.github.charlietap.chasm.system1.internal

internal object DescriptorStatLayout {
    const val SIZE = 24
    const val FILETYPE = 0
    const val FLAGS = 2
    const val RIGHTS = 8
    const val INHERITED_RIGHTS = 16
}

internal object StatLayout {
    const val SIZE = 64
    const val DEVICE = 0
    const val INODE = 8
    const val FILETYPE = 16
    const val LINK_COUNT = 24
    const val FILE_SIZE = 32
    const val ACCESS_TIME = 40
    const val MODIFICATION_TIME = 48
    const val CHANGE_TIME = 56
}

internal object PreopenStatLayout {
    const val SIZE = 8
    const val TAG = 0
    const val NAME_LENGTH = 4
}

internal object DirectoryEntryLayout {
    const val SIZE = 24
    const val NEXT_COOKIE = 0
    const val INODE = 8
    const val NAME_LENGTH = 16
    const val FILETYPE = 20
}

internal object SubscriptionLayout {
    const val SIZE = 48
    const val USER_DATA = 0
    const val TAG = 8
    const val DESCRIPTOR = 16
    const val CLOCK_ID = 16
    const val TIMEOUT = 24
    const val PRECISION = 32
    const val CLOCK_FLAGS = 40
}

internal object EventLayout {
    const val SIZE = 32
    const val USER_DATA = 0
    const val ERRNO = 8
    const val TYPE = 10
    const val BYTE_COUNT = 16
    const val FLAGS = 24
}

internal object LookupFlags {
    const val SYMLINK_FOLLOW = 1 shl 0
}

internal object ClockId {
    const val REALTIME = 0
    const val MONOTONIC = 1
}

internal object ClockFlags {
    const val ABSOLUTE_TIME = 1 shl 0
}

internal object EventType {
    const val CLOCK = 0
    const val READ = 1
    const val WRITE = 2
}

internal object EventFlags {
    const val HANGUP = 1 shl 0
}

internal object Rights {
    const val FD_DATASYNC = 1L shl 0
    const val FD_READ = 1L shl 1
    const val FD_SEEK = 1L shl 2
    const val FD_FDSTAT_SET_FLAGS = 1L shl 3
    const val FD_SYNC = 1L shl 4
    const val FD_TELL = 1L shl 5
    const val FD_WRITE = 1L shl 6
    const val FD_ADVISE = 1L shl 7
    const val FD_ALLOCATE = 1L shl 8
    const val PATH_CREATE_DIRECTORY = 1L shl 9
    const val PATH_CREATE_FILE = 1L shl 10
    const val PATH_LINK_SOURCE = 1L shl 11
    const val PATH_LINK_TARGET = 1L shl 12
    const val PATH_OPEN = 1L shl 13
    const val FD_READDIR = 1L shl 14
    const val PATH_READLINK = 1L shl 15
    const val PATH_RENAME_SOURCE = 1L shl 16
    const val PATH_RENAME_TARGET = 1L shl 17
    const val PATH_FILESTAT_GET = 1L shl 18
    const val PATH_FILESTAT_SET_SIZE = 1L shl 19
    const val PATH_FILESTAT_SET_TIMES = 1L shl 20
    const val FD_FILESTAT_GET = 1L shl 21
    const val FD_FILESTAT_SET_SIZE = 1L shl 22
    const val FD_FILESTAT_SET_TIMES = 1L shl 23
    const val PATH_SYMLINK = 1L shl 24
    const val PATH_REMOVE_DIRECTORY = 1L shl 25
    const val PATH_UNLINK_FILE = 1L shl 26
    const val POLL_FD_READWRITE = 1L shl 27
    const val SOCK_SHUTDOWN = 1L shl 28
    const val SOCK_ACCEPT = 1L shl 29
}
