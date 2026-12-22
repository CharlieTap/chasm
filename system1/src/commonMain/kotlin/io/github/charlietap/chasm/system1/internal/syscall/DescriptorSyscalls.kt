package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.system1.internal.DescriptorStatLayout
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.PreopenStatLayout
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.system1.internal.inheritedRights
import io.github.charlietap.chasm.system1.internal.rights
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import io.github.charlietap.chasm.wasi.internal.descriptor.Pollable
import io.github.charlietap.chasm.wasi.internal.descriptor.Readable
import io.github.charlietap.chasm.wasi.internal.descriptor.Writable
import io.github.charlietap.chasm.wasi.internal.holds

private const val DIRECTORY_PREOPEN = 0

internal class DescriptorSyscalls(
    private val session: Session,
    private val table: DescriptorTable,
    private val waiter: Waiter,
) {

    fun read(
        fd: Int,
        vectorsPointer: Int,
        vectorCount: Int,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val readable = entry.descriptor as? Readable
        if (readable == null || !entry.canRead) {
            return Errno.BADF
        }

        return transfer(entry, vectorsPointer, vectorCount, resultPointer) {
            readable.read(session.memory, session.vectors)
        }
    }

    fun write(
        fd: Int,
        vectorsPointer: Int,
        vectorCount: Int,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val writable = entry.descriptor as? Writable
        if (writable == null || !entry.canWrite) {
            return Errno.BADF
        }

        return transfer(entry, vectorsPointer, vectorCount, resultPointer) {
            writable.write(session.memory, session.vectors)
        }
    }

    fun close(fd: Int): Errno {
        val entry = table.remove(fd) ?: return Errno.BADF
        return entry.descriptor.close()
    }

    fun renumber(
        from: Int,
        to: Int,
    ): Errno {
        return table.move(from, to)
    }

    fun descriptorStat(
        fd: Int,
        resultPointer: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        val memory = session.memory
        if (!memory.holds(resultPointer, DescriptorStatLayout.SIZE)) {
            return Errno.FAULT
        }

        memory.writeByte(resultPointer + DescriptorStatLayout.FILETYPE, entry.descriptor.type.code)
        memory.writeShort(resultPointer + DescriptorStatLayout.FLAGS, entry.flags.toShort())
        memory.writeLong(resultPointer + DescriptorStatLayout.RIGHTS, entry.rights())
        memory.writeLong(resultPointer + DescriptorStatLayout.INHERITED_RIGHTS, entry.inheritedRights())

        return Errno.SUCCESS
    }

    fun setFlags(
        fd: Int,
        flags: Int,
    ): Errno {

        val entry = table[fd] ?: return Errno.BADF
        if (flags and DescriptorFlags.ALL.inv() != 0) {
            return Errno.INVAL
        }

        val descriptor = entry.descriptor
        val changeableFlags = when (descriptor) {
            is File -> DescriptorFlags.APPEND or DescriptorFlags.NONBLOCKING
            is Pollable -> DescriptorFlags.NONBLOCKING
            else -> 0
        }
        if ((flags xor entry.flags) and changeableFlags.inv() != 0) {
            return Errno.NOTSUP
        }

        val applied = if (descriptor is File) {
            descriptor.setFlags(flags and changeableFlags)
        } else {
            Errno.SUCCESS
        }
        if (applied == Errno.SUCCESS) {
            entry.flags = flags
        }

        return applied
    }

    fun setRights(fd: Int): Errno {
        return if (table[fd] == null) Errno.BADF else Errno.NOTSUP
    }

    fun preopenStat(
        fd: Int,
        resultPointer: Int,
    ): Errno {

        val guestPath = table[fd]?.guestPath ?: return Errno.BADF
        if (!session.memory.holds(resultPointer, PreopenStatLayout.SIZE)) {
            return Errno.FAULT
        }

        session.memory.writeInt(resultPointer + PreopenStatLayout.TAG, DIRECTORY_PREOPEN)
        session.memory.writeInt(resultPointer + PreopenStatLayout.NAME_LENGTH, guestPath.size)

        return Errno.SUCCESS
    }

    fun preopenName(
        fd: Int,
        pathPointer: Int,
        length: Int,
    ): Errno {

        val guestPath = table[fd]?.guestPath ?: return Errno.BADF
        if (length.toUInt() < guestPath.size.toUInt()) {
            return Errno.NAMETOOLONG
        }
        if (!session.memory.holds(pathPointer, guestPath.size)) {
            return Errno.FAULT
        }

        session.memory.write(pathPointer, guestPath, 0, guestPath.size)

        return Errno.SUCCESS
    }

    private inline fun transfer(
        entry: DescriptorEntry,
        vectorsPointer: Int,
        vectorCount: Int,
        resultPointer: Int,
        attempt: () -> Completion,
    ): Errno {

        if (!session.memory.holds(resultPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        val loaded = session.loadVectors(vectorsPointer, vectorCount)
        if (loaded != Errno.SUCCESS) {
            return loaded
        }

        val completion = waiter.completeWhenReady(entry, attempt)
        if (completion.failed) {
            return completion.errno
        }

        session.memory.writeInt(resultPointer, completion.word.toInt())

        return Errno.SUCCESS
    }
}
