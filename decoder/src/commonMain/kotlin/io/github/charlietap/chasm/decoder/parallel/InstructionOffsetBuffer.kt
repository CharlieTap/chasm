package io.github.charlietap.chasm.decoder.parallel

internal class InstructionOffsetBuffer {

    private var offsets = IntArray(INITIAL_CAPACITY)
    private var size = 0

    fun clear() {
        size = 0
    }

    fun add(offset: Int) {
        if (size == offsets.size) {
            offsets = offsets.copyOf(size * 2)
        }
        offsets[size++] = offset
    }

    fun toIntArray(): IntArray {
        return offsets.copyOf(size)
    }

    private companion object {
        const val INITIAL_CAPACITY = 1024
    }
}
