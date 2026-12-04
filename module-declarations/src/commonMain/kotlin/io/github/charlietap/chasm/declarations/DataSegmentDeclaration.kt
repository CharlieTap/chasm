package io.github.charlietap.chasm.declarations

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Index

@InternalChasmApi
data class DataSegmentDeclaration(
    val bytes: ByteArray,
    val mode: Mode,
) {

    sealed interface Mode {

        data object Passive : Mode

        data class Active(
            val memoryIndex: Index.MemoryIndex,
            val offset: ConstantExpression,
        ) : Mode
    }

    override fun equals(other: Any?): Boolean {
        return this === other || other is DataSegmentDeclaration && bytes.contentEquals(other.bytes) && mode == other.mode
    }

    override fun hashCode(): Int {
        return 31 * bytes.contentHashCode() + mode.hashCode()
    }
}

@InternalChasmApi
fun interface DataSource {

    fun open(): DataReader
}

@InternalChasmApi
interface DataReader : AutoCloseable {

    val length: Long?
        get() = null

    fun read(
        offset: Long,
        size: Int,
    ): ByteArray

    fun read(
        offset: Long,
        size: Int,
        destination: ByteArray,
        destinationOffset: Int,
    ) {
        read(offset, size).copyInto(destination, destinationOffset)
    }
}
