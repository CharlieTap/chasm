package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.decode
import io.github.charlietap.chasm.wasi.internal.flush
import io.github.charlietap.chasm.wasi.internal.newTextDecoder

internal class ConsoleOutput(
    private val print: (String) -> Unit,
) : Writable,
    Pollable {

    override val type = Filetype.CHARACTER_DEVICE
    override val readyToRead = false
    override val readyToWrite = true
    override val readableBytes = 0L
    override val writableBytes = 0L
    override val hangup = false

    private val decoder = newTextDecoder()
    private val line = StringBuilder()

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        for (index in 0 until vectors.count) {
            val pointer = vectors.pointer(index)
            val bytes = memory.bytes.subarray(pointer, pointer + vectors.length(index))
            printLines(decode(decoder, bytes))
        }

        return Completion(vectors.byteCount)
    }

    override suspend fun awaitChange() {}

    override fun close(): Errno {

        printLines(flush(decoder))
        if (line.isNotEmpty()) {
            printLine()
        }

        return Errno.SUCCESS
    }

    private fun printLines(text: String) {

        var start = 0
        var end = text.indexOf('\n')
        while (end >= 0) {
            line.append(text, start, end)
            printLine()
            start = end + 1
            end = text.indexOf('\n', start)
        }

        line.append(text, start, text.length)
    }

    private fun printLine() {
        print(line.toString())
        line.clear()
    }
}
