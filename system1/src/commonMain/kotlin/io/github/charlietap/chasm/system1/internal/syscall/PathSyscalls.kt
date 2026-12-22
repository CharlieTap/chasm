package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.LookupFlags
import io.github.charlietap.chasm.system1.internal.Rights
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.StatLayout
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.holds
import io.github.charlietap.chasm.wasi.internal.path.PathResolver

private const val MAX_PATH_LENGTH = 65536
private const val READ_RIGHTS = Rights.FD_READ or Rights.FD_READDIR
private const val WRITE_RIGHTS = Rights.FD_WRITE or Rights.FD_ALLOCATE or Rights.FD_FILESTAT_SET_SIZE

internal class PathSyscalls(
    private val session: Session,
    private val table: DescriptorTable,
    private val resolver: PathResolver,
) {

    fun open(
        fd: Int,
        lookupFlags: Int,
        pathPointer: Int,
        pathLength: Int,
        openFlags: Int,
        rights: Long,
        descriptorFlags: Int,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        if (!session.memory.holds(resultPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        val creates = openFlags and OpenFlags.CREATE != 0
        if (creates && openFlags and OpenFlags.DIRECTORY != 0) {
            return Errno.INVAL
        }

        val canRead = rights and READ_RIGHTS != 0L
        val canWrite = rights and WRITE_RIGHTS != 0L
        val changes = canWrite || creates || openFlags and OpenFlags.TRUNCATE != 0
        val outcome = resolve(fd, pathPointer, pathLength, follows(lookupFlags), changes) { directory, name, mustBeDirectory ->
            when {
                !mustBeDirectory -> directory.open(name, openFlags, descriptorFlags, canRead, canWrite)
                creates -> Errno.ISDIR
                else -> directory.open(name, openFlags or OpenFlags.DIRECTORY, descriptorFlags, canRead, canWrite)
            }
        }

        val opened = when (outcome) {
            is Value -> outcome.value
            is Errno -> return outcome
        }
        if (opened is Directory && rights and Rights.FD_WRITE != 0L) {
            opened.close()
            return Errno.ISDIR
        }

        return insertOpened(DescriptorEntry(opened, canRead, canWrite, descriptorFlags, entry.readOnly), resultPointer)
    }

    fun createDirectory(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
    ): Errno {
        return resolve(fd, pathPointer, pathLength, changes = true) { directory, name, _ ->
            directory.createDirectory(name)
        }.toErrno()
    }

    fun removeDirectory(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
    ): Errno {
        return resolve(fd, pathPointer, pathLength, changes = true, refusesDot = true) { directory, name, _ ->
            directory.removeDirectory(name)
        }.toErrno()
    }

    fun unlink(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
    ): Errno {
        return resolve(fd, pathPointer, pathLength, changes = true) { directory, name, mustBeDirectory ->
            if (mustBeDirectory) {
                statLeaf(directory, name, followLast = false, mustBeDirectory = true).andThen { Errno.ISDIR }
            } else {
                directory.unlink(name)
            }
        }.toErrno()
    }

    fun stat(
        fd: Int,
        lookupFlags: Int,
        pathPointer: Int,
        pathLength: Int,
        resultPointer: Int,
    ): Errno {

        if (!session.memory.holds(resultPointer, StatLayout.SIZE)) {
            return Errno.FAULT
        }

        val followLast = follows(lookupFlags)
        return resolve(fd, pathPointer, pathLength, followLast) { directory, name, mustBeDirectory ->
            statLeaf(directory, name, followLast, mustBeDirectory)
        }.toErrno().andThen {
            session.memory.writeStat(resultPointer, session.stat)
            Errno.SUCCESS
        }
    }

    fun setTimes(
        fd: Int,
        lookupFlags: Int,
        pathPointer: Int,
        pathLength: Int,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {

        if (!validTimestampFlags(timestampFlags)) {
            return Errno.INVAL
        }

        val followLast = follows(lookupFlags)
        return resolve(fd, pathPointer, pathLength, followLast, changes = true) { directory, name, mustBeDirectory ->
            statLeaf(directory, name, followLast, mustBeDirectory).andThen {
                directory.setTimes(name, accessTime, modificationTime, timestampFlags)
            }
        }.toErrno()
    }

    fun readLink(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
        bufferPointer: Int,
        bufferLength: Int,
        resultPointer: Int,
    ): Errno {

        val memory = session.memory
        if (!memory.holds(bufferPointer, bufferLength) || !memory.holds(resultPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        val outcome = resolve(fd, pathPointer, pathLength) { directory, name, mustBeDirectory ->
            if (mustBeDirectory) {
                statLeaf(directory, name, followLast = false, mustBeDirectory = true).andThen { Errno.INVAL }
            } else {
                directory.readLink(name)
            }
        }

        return when (outcome) {
            is Value -> {
                val target = outcome.value.encodeToByteArray()
                val count = minOf(target.size, bufferLength)
                memory.write(bufferPointer, target, 0, count)
                memory.writeInt(resultPointer, count)
                Errno.SUCCESS
            }
            is Errno -> outcome
        }
    }

    fun symlink(
        targetPointer: Int,
        targetLength: Int,
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
    ): Errno {

        val target = when (val read = readPath(targetPointer, targetLength)) {
            is Value -> read.value
            is Errno -> return read
        }
        if (target.startsWith('/')) {
            return Errno.PERM
        }

        return resolve(fd, pathPointer, pathLength, changes = true) { directory, name, mustBeDirectory ->
            if (mustBeDirectory) {
                refuseTrailingSlash(directory, name)
            } else {
                directory.symlink(target, name)
            }
        }.toErrno()
    }

    fun rename(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
        targetFd: Int,
        targetPathPointer: Int,
        targetPathLength: Int,
    ): Errno {
        return resolve(fd, pathPointer, pathLength, changes = true, refusesDot = true) { source, name, sourceMustBeDirectory ->
            resolve(
                fd = targetFd,
                pathPointer = targetPathPointer,
                pathLength = targetPathLength,
                changes = true,
                refusesDot = true,
            ) { target, targetName, targetMustBeDirectory ->
                if (sourceMustBeDirectory || targetMustBeDirectory) {
                    renameDirectory(source, name, target, targetName)
                } else {
                    source.rename(name, target, targetName)
                }
            }
        }.toErrno()
    }

    fun link(
        fd: Int,
        lookupFlags: Int,
        pathPointer: Int,
        pathLength: Int,
        targetFd: Int,
        targetPathPointer: Int,
        targetPathLength: Int,
    ): Errno {

        val followLast = follows(lookupFlags)
        return resolve(fd, pathPointer, pathLength, followLast, changes = true) { source, name, sourceMustBeDirectory ->
            statLeaf(source, name, followLast, sourceMustBeDirectory).andThen {
                resolve(targetFd, targetPathPointer, targetPathLength, changes = true) { target, targetName, targetMustBeDirectory ->
                    if (targetMustBeDirectory) {
                        refuseTrailingSlash(target, targetName)
                    } else {
                        source.link(name, target, targetName)
                    }
                }.toErrno()
            }
        }.toErrno()
    }

    private inline fun <T> resolve(
        fd: Int,
        pathPointer: Int,
        pathLength: Int,
        followLast: Boolean = false,
        changes: Boolean = false,
        refusesDot: Boolean = false,
        operation: (directory: Directory, name: String, mustBeDirectory: Boolean) -> Outcome<T>,
    ): Outcome<T> {

        val entry = table[fd] ?: return Errno.BADF
        val base = entry.descriptor as? Directory ?: return Errno.NOTDIR
        if (changes && entry.readOnly) {
            return Errno.ROFS
        }

        val path = when (val read = readPath(pathPointer, pathLength)) {
            is Value -> read.value
            is Errno -> return read
        }
        if (refusesDot && endsInDot(path)) {
            return Errno.INVAL
        }

        return resolver.resolve(base, path, followLast, operation)
    }

    private fun readPath(
        pointer: Int,
        length: Int,
    ): Outcome<String> {

        if (!session.memory.holds(pointer, length)) {
            return Errno.FAULT
        }
        if (length > MAX_PATH_LENGTH) {
            return Errno.NAMETOOLONG
        }

        val bytes = ByteArray(length)
        session.memory.read(pointer, bytes, 0, length)

        return try {
            Value(bytes.decodeToString(throwOnInvalidSequence = true))
        } catch (_: CharacterCodingException) {
            Errno.ILSEQ
        }
    }

    private fun insertOpened(
        entry: DescriptorEntry,
        resultPointer: Int,
    ): Errno {
        return when (val inserted = table.insert(entry)) {
            is Value -> {
                session.memory.writeInt(resultPointer, inserted.value)
                Errno.SUCCESS
            }
            is Errno -> {
                entry.descriptor.close()
                inserted
            }
        }
    }

    private fun statLeaf(
        directory: Directory,
        name: String,
        followLast: Boolean,
        mustBeDirectory: Boolean,
    ): Errno {

        val errno = directory.stat(name, session.stat)
        val type = session.stat.type

        return when {
            errno != Errno.SUCCESS -> errno
            type == Filetype.SYMBOLIC_LINK && (followLast || mustBeDirectory) -> Errno.LOOP
            type != Filetype.DIRECTORY && mustBeDirectory -> Errno.NOTDIR
            else -> Errno.SUCCESS
        }
    }

    private fun renameDirectory(
        source: Directory,
        name: String,
        target: Directory,
        targetName: String,
    ): Errno {
        return source.stat(name, session.stat).andThen {
            if (session.stat.type == Filetype.DIRECTORY) {
                source.rename(name, target, targetName)
            } else {
                Errno.NOTDIR
            }
        }
    }

    private fun refuseTrailingSlash(
        directory: Directory,
        name: String,
    ): Errno {
        return directory.stat(name, session.stat).andThen {
            if (session.stat.type == Filetype.DIRECTORY) Errno.EXIST else Errno.NOTDIR
        }
    }

    private fun endsInDot(path: String): Boolean {
        val trimmed = path.trimEnd('/')
        return trimmed == "." || trimmed.endsWith("/.")
    }

    private fun follows(lookupFlags: Int): Boolean {
        return lookupFlags and LookupFlags.SYMLINK_FOLLOW != 0
    }

    private inline fun Errno.andThen(next: () -> Errno): Errno {
        return if (this == Errno.SUCCESS) next() else this
    }

    private fun Outcome<Nothing>.toErrno(): Errno {
        return when (this) {
            is Value -> value
            is Errno -> this
        }
    }
}
