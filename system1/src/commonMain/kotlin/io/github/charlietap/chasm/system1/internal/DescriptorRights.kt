package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.File

private const val STREAM_RIGHTS = Rights.FD_FDSTAT_SET_FLAGS or
    Rights.FD_FILESTAT_GET or
    Rights.POLL_FD_READWRITE

private const val FILE_RIGHTS = STREAM_RIGHTS or
    Rights.FD_SEEK or
    Rights.FD_TELL or
    Rights.FD_ADVISE or
    Rights.FD_SYNC or
    Rights.FD_DATASYNC

private const val FILE_WRITE_RIGHTS = Rights.FD_WRITE or
    Rights.FD_ALLOCATE or
    Rights.FD_FILESTAT_SET_SIZE or
    Rights.FD_FILESTAT_SET_TIMES

private const val DIRECTORY_RIGHTS = Rights.FD_FDSTAT_SET_FLAGS or
    Rights.FD_FILESTAT_GET or
    Rights.FD_SYNC or
    Rights.FD_DATASYNC or
    Rights.FD_READDIR or
    Rights.PATH_OPEN or
    Rights.PATH_READLINK or
    Rights.PATH_FILESTAT_GET

private const val DIRECTORY_WRITE_RIGHTS = Rights.FD_FILESTAT_SET_TIMES or
    Rights.PATH_CREATE_DIRECTORY or
    Rights.PATH_CREATE_FILE or
    Rights.PATH_LINK_SOURCE or
    Rights.PATH_LINK_TARGET or
    Rights.PATH_RENAME_SOURCE or
    Rights.PATH_RENAME_TARGET or
    Rights.PATH_FILESTAT_SET_TIMES or
    Rights.PATH_SYMLINK or
    Rights.PATH_REMOVE_DIRECTORY or
    Rights.PATH_UNLINK_FILE

internal fun DescriptorEntry.rights(): Long {
    return when (descriptor) {
        is Directory -> directoryRights(writable = !readOnly)
        is File -> fileRights(canRead, canWrite)
        else -> streamRights(canRead, canWrite)
    }
}

internal fun DescriptorEntry.inheritedRights(): Long {
    return when (descriptor) {
        is Directory -> directoryRights(writable = !readOnly) or fileRights(readable = true, writable = !readOnly)
        else -> 0
    }
}

private fun directoryRights(writable: Boolean): Long {
    return if (writable) DIRECTORY_RIGHTS or DIRECTORY_WRITE_RIGHTS else DIRECTORY_RIGHTS
}

private fun fileRights(
    readable: Boolean,
    writable: Boolean,
): Long {

    val read = if (readable) Rights.FD_READ else 0
    val write = if (writable) FILE_WRITE_RIGHTS else 0

    return FILE_RIGHTS or read or write
}

private fun streamRights(
    readable: Boolean,
    writable: Boolean,
): Long {

    val read = if (readable) Rights.FD_READ else 0
    val write = if (writable) Rights.FD_WRITE else 0

    return STREAM_RIGHTS or read or write
}
