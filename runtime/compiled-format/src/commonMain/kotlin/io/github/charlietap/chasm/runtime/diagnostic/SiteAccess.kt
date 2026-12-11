package io.github.charlietap.chasm.runtime.diagnostic

import io.github.charlietap.chasm.InternalChasmApi
import kotlin.jvm.JvmInline

@InternalChasmApi
@JvmInline
value class SiteAccess(val packed: Long) {

    constructor(
        memory: Int,
        isWrite: Boolean,
        width: Int,
        addend: Long,
    ) : this(pack(memory, isWrite, width, addend))

    val memory: Int
        get() {
            return (packed ushr MEMORY_SHIFT).toInt()
        }

    val isWrite: Boolean
        get() {
            return (packed ushr WRITE_SHIFT) and 1L == 1L
        }

    val width: Int
        get() {
            return 1 shl (packed and WIDTH_MASK).toInt()
        }

    val addend: Long
        get() {
            return (packed ushr ADDEND_SHIFT) and ADDEND_MASK
        }

    companion object {

        val NONE = SiteAccess(-1L)

        private const val MAX_WIDTH = 128
        private const val WIDTH_MASK = 7L
        private const val WRITE_SHIFT = 3
        private const val ADDEND_SHIFT = 4
        private const val ADDEND_MASK = 0x1_FFFF_FFFFL
        private const val MEMORY_SHIFT = 37

        private fun pack(
            memory: Int,
            isWrite: Boolean,
            width: Int,
            addend: Long,
        ): Long {

            require(width.countOneBits() == 1 && width <= MAX_WIDTH) { "access width $width" }
            require(addend in 0..ADDEND_MASK) { "access addend $addend" }

            val writeBit = if (isWrite) 1L else 0L

            return width.countTrailingZeroBits().toLong() or
                (writeBit shl WRITE_SHIFT) or
                (addend shl ADDEND_SHIFT) or
                (memory.toLong() shl MEMORY_SHIFT)
        }
    }
}
