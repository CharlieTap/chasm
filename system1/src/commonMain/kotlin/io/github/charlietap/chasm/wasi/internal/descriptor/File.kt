package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.Stat

internal interface File :
    Readable,
    Writable,
    Seekable {

    fun readAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion

    fun writeAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion

    fun sync(): Errno

    fun syncData(): Errno

    fun resize(size: Long): Errno

    fun advise(
        offset: Long,
        length: Long,
        advice: Int,
    ): Errno

    fun setFlags(flags: Int): Errno

    fun stat(destination: Stat): Errno

    fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno
}
