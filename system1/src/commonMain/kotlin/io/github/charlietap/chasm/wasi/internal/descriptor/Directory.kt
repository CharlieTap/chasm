package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Stat

internal interface Directory : Descriptor {

    fun openDirectory(name: String): Outcome<Directory>

    fun readLink(name: String): Outcome<String>

    fun open(
        name: String,
        openFlags: Int,
        descriptorFlags: Int,
        canRead: Boolean,
        canWrite: Boolean,
    ): Outcome<Descriptor>

    fun stat(
        name: String,
        destination: Stat,
    ): Errno

    fun setTimes(
        name: String,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno

    fun createDirectory(name: String): Errno

    fun removeDirectory(name: String): Errno

    fun unlink(name: String): Errno

    fun symlink(
        targetPath: String,
        name: String,
    ): Errno

    fun link(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno

    fun rename(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno

    fun stat(destination: Stat): Errno

    fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno

    fun sync(): Errno

    fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ): Errno
}
