package io.github.charlietap.chasm.wasi.internal

internal class IoVectors {

    private var pairs = IntArray(32)

    var arrayPointer: Int = 0
        private set

    var count: Int = 0
        private set

    var byteCount: Long = 0
        private set

    fun load(
        memory: GuestMemory,
        pointer: Int,
        count: Int,
    ): Errno {

        if (count < 0 || !memory.holds(pointer, count * IoVectorLayout.SIZE)) {
            return Errno.FAULT
        }

        if (pairs.size < count * 2) {
            pairs = IntArray(maxOf(count, pairs.size) * 2)
        }

        var total = 0L
        for (index in 0 until count) {

            val vector = pointer + index * IoVectorLayout.SIZE
            val bufferPointer = memory.readInt(vector + IoVectorLayout.BUFFER_POINTER)
            val bufferLength = memory.readInt(vector + IoVectorLayout.BUFFER_LENGTH)
            if (!memory.holds(bufferPointer, bufferLength)) {
                return Errno.FAULT
            }

            pairs[index * 2] = bufferPointer
            pairs[index * 2 + 1] = bufferLength
            total += bufferLength
        }

        arrayPointer = pointer
        this.count = count
        byteCount = total

        return Errno.SUCCESS
    }

    fun pointer(index: Int): Int {
        return pairs[index * 2]
    }

    fun length(index: Int): Int {
        return pairs[index * 2 + 1]
    }
}
