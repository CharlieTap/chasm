package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import java.io.ByteArrayOutputStream

internal class PayloadWriter {

    private val bytes = ByteArrayOutputStream()

    val size: Long
        get() = bytes.size().toLong()

    fun append(value: ByteArray): Long {

        val offset = size
        bytes.write(value)

        return offset
    }

    fun zeros(count: Int) {
        bytes.write(ByteArray(count))
    }

    fun toByteArray(): ByteArray {
        return bytes.toByteArray()
    }
}
