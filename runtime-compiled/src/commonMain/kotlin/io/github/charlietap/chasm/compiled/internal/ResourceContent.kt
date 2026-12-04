package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.declarations.DataReader
import java.nio.ByteBuffer

internal sealed interface ResourceContent {

    val length: Long

    fun reader(path: String): DataReader

    class Mapped(
        private val bytes: ByteBuffer,
    ) : ResourceContent {

        override val length: Long
            get() = bytes.capacity().toLong()

        override fun reader(path: String): DataReader {
            return MappedReader(path, bytes)
        }
    }

    class Loaded(
        private val bytes: ByteArray,
    ) : ResourceContent {

        override val length: Long
            get() = bytes.size.toLong()

        override fun reader(path: String): DataReader {
            return ByteArrayDataReader(bytes)
        }
    }
}
