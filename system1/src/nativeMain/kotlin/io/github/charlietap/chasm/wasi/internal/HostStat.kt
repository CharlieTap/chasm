package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.wasi.internal.host.s1_stat
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr

internal inline fun Stat.readFrom(query: (status: CPointer<s1_stat>) -> Long): Errno {
    return memScoped {

        val status = alloc<s1_stat>()
        val errno = errnoOf(query(status.ptr))
        if (errno == Errno.SUCCESS) {
            device = status.device
            inode = status.inode
            type = Filetype.entries[status.type.toInt()]
            linkCount = status.links
            size = status.size
            accessTime = status.accessed
            modificationTime = status.modified
            changeTime = status.changed
        }

        errno
    }
}
