package io.github.charlietap.chasm.compiled.internal.instantiation

import io.github.charlietap.chasm.declarations.DataReader
import java.io.IOException

internal class FailingDataReader : DataReader {

    override fun read(
        offset: Long,
        size: Int,
    ): ByteArray {
        throw IOException("the payload cannot be read")
    }

    override fun close() {
        return
    }
}
