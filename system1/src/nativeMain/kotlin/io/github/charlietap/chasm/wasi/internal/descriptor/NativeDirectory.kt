package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.host.s1_close
import io.github.charlietap.chasm.wasi.internal.host.s1_enter
import io.github.charlietap.chasm.wasi.internal.host.s1_link
import io.github.charlietap.chasm.wasi.internal.host.s1_make_directory
import io.github.charlietap.chasm.wasi.internal.host.s1_open
import io.github.charlietap.chasm.wasi.internal.host.s1_read_link
import io.github.charlietap.chasm.wasi.internal.host.s1_remove_directory
import io.github.charlietap.chasm.wasi.internal.host.s1_rename
import io.github.charlietap.chasm.wasi.internal.host.s1_set_times_at
import io.github.charlietap.chasm.wasi.internal.host.s1_stat
import io.github.charlietap.chasm.wasi.internal.host.s1_stat_at
import io.github.charlietap.chasm.wasi.internal.host.s1_symlink
import io.github.charlietap.chasm.wasi.internal.host.s1_sync
import io.github.charlietap.chasm.wasi.internal.host.s1_unlink
import io.github.charlietap.chasm.wasi.internal.outcomeOf
import io.github.charlietap.chasm.wasi.internal.readFrom
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.readBytes

private const val READ_ACCESS = 1
private const val WRITE_ACCESS = 2
private const val LINK_LIMIT = 32768

internal class NativeDirectory(
    private val handle: Int,
) : Directory {

    override val type: Filetype = Filetype.DIRECTORY

    private val listing = NativeDirectoryListing(handle)

    override fun openDirectory(name: String): Outcome<Directory> {
        return outcomeOf(s1_enter(handle, name)) { opened -> NativeDirectory(opened.toInt()) }
    }

    override fun readLink(name: String): Outcome<String> {
        return memScoped {
            val buffer = allocArray<ByteVar>(LINK_LIMIT)
            outcomeOf(s1_read_link(handle, name, buffer, LINK_LIMIT.toLong())) { length ->
                buffer.readBytes(length.toInt()).decodeToString()
            }
        }
    }

    override fun open(
        name: String,
        openFlags: Int,
        descriptorFlags: Int,
        canRead: Boolean,
        canWrite: Boolean,
    ): Outcome<Descriptor> {

        val readAccess = if (canRead) READ_ACCESS else 0
        val writeAccess = if (canWrite) WRITE_ACCESS else 0

        return outcomeOf(s1_open(handle, name, openFlags, descriptorFlags, readAccess or writeAccess)) { opened ->

            val openedHandle = opened.toInt()
            val openedType = Filetype.entries[(opened shr Int.SIZE_BITS).toInt()]

            if (openedType == Filetype.DIRECTORY) {
                NativeDirectory(openedHandle)
            } else {
                hostFile(openedHandle, openedType, descriptorFlags)
            }
        }
    }

    override fun stat(
        name: String,
        destination: Stat,
    ): Errno {
        return destination.readFrom { status -> s1_stat_at(handle, name, status) }
    }

    override fun stat(destination: Stat): Errno {
        return destination.readFrom { status -> s1_stat(handle, status) }
    }

    override fun setTimes(
        name: String,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return errnoOf(s1_set_times_at(handle, name, accessTime, modificationTime, timestampFlags))
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return setTimes(".", accessTime, modificationTime, timestampFlags)
    }

    override fun createDirectory(name: String): Errno {
        return errnoOf(s1_make_directory(handle, name))
    }

    override fun removeDirectory(name: String): Errno {
        return errnoOf(s1_remove_directory(handle, name))
    }

    override fun unlink(name: String): Errno {
        return errnoOf(s1_unlink(handle, name))
    }

    override fun symlink(
        targetPath: String,
        name: String,
    ): Errno {
        return errnoOf(s1_symlink(targetPath, handle, name))
    }

    override fun link(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {
        val target = targetDirectory as NativeDirectory
        return errnoOf(s1_link(handle, name, target.handle, targetName))
    }

    override fun rename(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {
        val target = targetDirectory as NativeDirectory
        return errnoOf(s1_rename(handle, name, target.handle, targetName))
    }

    override fun sync(): Errno {
        return errnoOf(s1_sync(handle))
    }

    override fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ): Errno {
        return listing.serve(cookie, sink)
    }

    override fun close(): Errno {
        return errnoOf(s1_close(handle))
    }
}
