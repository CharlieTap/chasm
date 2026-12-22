package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.host.s1_close_entries
import io.github.charlietap.chasm.wasi.internal.host.s1_entry
import io.github.charlietap.chasm.wasi.internal.host.s1_next_entry
import io.github.charlietap.chasm.wasi.internal.host.s1_open_entries
import io.github.charlietap.chasm.wasi.internal.outcomeOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes

internal class NativeDirectoryListing(
    private val handle: Int,
) {

    private var entries: List<Entry>? = null

    fun serve(
        cookie: Long,
        sink: DirectorySink,
    ): Errno {

        if (cookie < 0) {
            return Errno.INVAL
        }

        val served = entries?.takeIf { cookie > 0 } ?: when (val read = readEntries()) {
            is Value -> read.value
            is Errno -> return read
        }
        entries = served

        var next = cookie
        var accepting = true
        while (accepting && next < served.size) {
            val entry = served[next.toInt()]
            next++
            accepting = sink.accept(next, entry.inode, entry.type, entry.name)
        }

        return Errno.SUCCESS
    }

    private fun readEntries(): Outcome<List<Entry>> {

        val stream = s1_open_entries(handle)
        if (stream < 0) {
            return errnoOf(stream)
        }

        val found = mutableListOf<Entry>()
        val end = memScoped {

            val entry = alloc<s1_entry>()
            var result = s1_next_entry(stream, entry.ptr)
            while (result > 0) {
                found += entry.toEntry()
                result = s1_next_entry(stream, entry.ptr)
            }

            result
        }
        s1_close_entries(stream)

        return outcomeOf(end) { found }
    }

    private fun s1_entry.toEntry(): Entry {
        val text = checkNotNull(name).readBytes(length.toInt()).decodeToString()
        return Entry(inode, Filetype.entries[type.toInt()], text)
    }

    private data class Entry(
        val inode: Long,
        val type: Filetype,
        val name: String,
    )
}
