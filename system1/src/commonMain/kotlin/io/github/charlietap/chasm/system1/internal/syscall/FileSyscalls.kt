package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.StatLayout
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import io.github.charlietap.chasm.wasi.internal.descriptor.Seekable
import io.github.charlietap.chasm.wasi.internal.holds

private const val LAST_ADVICE = 5

internal class FileSyscalls(
    private val session: Session,
    private val table: DescriptorTable,
    private val entryWriter: DirectoryEntryWriter,
) {

    fun readAt(
        fd: Int,
        vectorsPointer: Int,
        vectorCount: Int,
        offset: Long,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd]
        if (entry == null || !entry.canRead) {
            return Errno.BADF
        }

        return transferAt(entry, vectorsPointer, vectorCount, offset, resultPointer) { file ->
            file.readAt(session.memory, session.vectors, offset)
        }
    }

    fun writeAt(
        fd: Int,
        vectorsPointer: Int,
        vectorCount: Int,
        offset: Long,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd]
        if (entry == null || !entry.canWrite) {
            return Errno.BADF
        }

        return transferAt(entry, vectorsPointer, vectorCount, offset, resultPointer) { file ->
            file.writeAt(session.memory, session.vectors, offset)
        }
    }

    fun seek(
        fd: Int,
        offset: Long,
        origin: Int,
        resultPointer: Int,
    ): Errno {

        if (origin !in SeekOrigin.START..SeekOrigin.END) {
            return Errno.INVAL
        }

        return writePosition(fd, resultPointer) { seekable -> seekable.seek(offset, origin) }
    }

    fun tell(
        fd: Int,
        resultPointer: Int,
    ): Errno {
        return writePosition(fd, resultPointer) { seekable -> seekable.tell() }
    }

    fun sync(fd: Int): Errno {
        val entry = table[fd] ?: return Errno.BADF
        return when (val descriptor = entry.descriptor) {
            is File -> descriptor.sync()
            is Directory -> descriptor.sync()
            else -> Errno.INVAL
        }
    }

    fun syncData(fd: Int): Errno {
        val entry = table[fd] ?: return Errno.BADF
        return when (val descriptor = entry.descriptor) {
            is File -> descriptor.syncData()
            is Directory -> descriptor.sync()
            else -> Errno.INVAL
        }
    }

    fun advise(
        fd: Int,
        offset: Long,
        length: Long,
        advice: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val file = entry.descriptor as? File ?: return entry.descriptor.notSeekable()
        if (offset < 0 || length < 0 || advice !in 0..LAST_ADVICE) {
            return Errno.INVAL
        }

        return file.advise(offset, length, advice)
    }

    fun allocate(fd: Int): Errno {
        val entry = table[fd] ?: return Errno.BADF
        return if (entry.descriptor is Directory) Errno.BADF else Errno.NOTSUP
    }

    fun fileStat(
        fd: Int,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        if (!session.memory.holds(resultPointer, StatLayout.SIZE)) {
            return Errno.FAULT
        }

        val stat = session.stat
        val errno = when (val descriptor = entry.descriptor) {
            is File -> descriptor.stat(stat)
            is Directory -> descriptor.stat(stat)
            else -> streamStat(descriptor, stat)
        }
        if (errno == Errno.SUCCESS) {
            session.memory.writeStat(resultPointer, stat)
        }

        return errno
    }

    fun resize(
        fd: Int,
        size: Long,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val file = entry.descriptor as? File
        if (file == null || !entry.canWrite || size < 0) {
            return Errno.INVAL
        }

        return file.resize(size)
    }

    fun setTimes(
        fd: Int,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        if (!validTimestampFlags(timestampFlags)) {
            return Errno.INVAL
        }
        if (entry.readOnly) {
            return Errno.ROFS
        }

        return when (val descriptor = entry.descriptor) {
            is File -> descriptor.setTimes(accessTime, modificationTime, timestampFlags)
            is Directory -> descriptor.setTimes(accessTime, modificationTime, timestampFlags)
            else -> Errno.INVAL
        }
    }

    fun readDirectory(
        fd: Int,
        bufferPointer: Int,
        bufferLength: Int,
        cookie: Long,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val directory = entry.descriptor as? Directory ?: return Errno.NOTDIR
        val memory = session.memory
        if (!memory.holds(bufferPointer, bufferLength) || !memory.holds(resultPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        entryWriter.start(bufferPointer, bufferLength)
        val errno = directory.readEntries(cookie, entryWriter)
        if (errno == Errno.SUCCESS) {
            memory.writeInt(resultPointer, entryWriter.writtenSince(bufferPointer))
        }

        return errno
    }

    private inline fun transferAt(
        entry: DescriptorEntry,
        vectorsPointer: Int,
        vectorCount: Int,
        offset: Long,
        resultPointer: Int,
        transfer: (file: File) -> Completion,
    ): Errno {

        val file = entry.descriptor as? File ?: return entry.descriptor.notSeekable()
        if (offset < 0) {
            return Errno.INVAL
        }
        if (!session.memory.holds(resultPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        val loaded = session.loadVectors(vectorsPointer, vectorCount)
        if (loaded != Errno.SUCCESS) {
            return loaded
        }

        val completion = transfer(file)
        if (completion.failed) {
            return completion.errno
        }

        session.memory.writeInt(resultPointer, completion.word.toInt())

        return Errno.SUCCESS
    }

    private inline fun writePosition(
        fd: Int,
        resultPointer: Int,
        move: (seekable: Seekable) -> Completion,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val seekable = entry.descriptor as? Seekable ?: return entry.descriptor.notSeekable()
        if (!session.memory.holds(resultPointer, Long.SIZE_BYTES)) {
            return Errno.FAULT
        }

        val completion = move(seekable)
        if (completion.failed) {
            return completion.errno
        }

        session.memory.writeLong(resultPointer, completion.word)

        return Errno.SUCCESS
    }

    private fun streamStat(
        descriptor: Descriptor,
        stat: Stat,
    ): Errno {
        stat.clear()
        stat.type = descriptor.type
        return Errno.SUCCESS
    }

    private fun Descriptor.notSeekable(): Errno {
        return if (this is Directory) Errno.BADF else Errno.SPIPE
    }
}
