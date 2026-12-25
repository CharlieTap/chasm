package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Value

private const val INITIAL_SLOTS = 16

internal const val MAX_DESCRIPTORS = 65536

internal class DescriptorTable(
    private val limit: Int,
) {

    private var entries = arrayOfNulls<DescriptorEntry>(INITIAL_SLOTS)
    private var searchStart = 0

    operator fun get(fd: Int): DescriptorEntry? {
        return entries.getOrNull(fd)
    }

    fun insert(entry: DescriptorEntry): Outcome<Int> {

        var fd = searchStart
        while (fd < entries.size && entries[fd] != null) {
            fd++
        }

        if (fd >= limit) {
            return Errno.MFILE
        }

        if (fd == entries.size) {
            entries = entries.copyOf(minOf(entries.size * 2, limit))
        }

        entries[fd] = entry
        searchStart = fd + 1

        return Value(fd)
    }

    fun remove(fd: Int): DescriptorEntry? {

        val entry = get(fd) ?: return null
        entries[fd] = null
        searchStart = minOf(searchStart, fd)

        return entry
    }

    fun move(
        from: Int,
        to: Int,
    ): Errno {

        val source = get(from) ?: return Errno.BADF
        val target = get(to) ?: return Errno.BADF
        if (from == to) {
            return Errno.SUCCESS
        }

        entries[to] = source
        entries[from] = null
        searchStart = minOf(searchStart, from)

        return target.descriptor.close()
    }

    fun clear() {
        for (fd in entries.indices) {
            remove(fd)?.descriptor?.close()
        }
    }
}
