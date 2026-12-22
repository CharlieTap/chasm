package io.github.charlietap.chasm.wasi.internal

import kotlin.concurrent.Volatile

private const val SEGMENT_SIZE = 8192

internal class ByteQueue(
    private val capacity: Int,
) {

    private var head = ByteSegment()
    private var headOffset = 0
    private var tail = head
    private var tailOffset = 0

    @Volatile
    private var addedCount = 0L

    @Volatile
    private var removedCount = 0L

    val size: Long
        get() {
            return addedCount - removedCount
        }

    val freeSpace: Long
        get() {
            return capacity - size
        }

    inline fun add(
        limit: Int,
        produce: (bytes: ByteArray, start: Int, size: Int, done: Int) -> Unit,
    ): Int {

        val room = minOf(freeSpace, limit.toLong()).toInt()
        var done = 0
        while (done < room) {

            if (tailOffset == tail.bytes.size) {
                val next = ByteSegment()
                tail.next = next
                tail = next
                tailOffset = 0
            }

            val size = minOf(room - done, tail.bytes.size - tailOffset)
            produce(tail.bytes, tailOffset, size, done)
            tailOffset += size
            done += size
        }

        addedCount += done

        return done
    }

    inline fun remove(
        limit: Int,
        consume: (bytes: ByteArray, start: Int, size: Int, done: Int) -> Unit,
    ): Int {

        val available = minOf(size, limit.toLong()).toInt()
        var done = 0
        while (done < available) {

            if (headOffset == head.bytes.size) {
                head = head.next!!
                headOffset = 0
            }

            val size = minOf(available - done, head.bytes.size - headOffset)
            consume(head.bytes, headOffset, size, done)
            headOffset += size
            done += size
        }

        removedCount += done

        return done
    }
}

internal class ByteSegment {

    val bytes = ByteArray(SEGMENT_SIZE)

    @Volatile
    var next: ByteSegment? = null
}
