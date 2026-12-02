package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class LongTable(
    val values: LongArray,
) {

    private val hash = values.contentHashCode()

    override fun equals(other: Any?): Boolean {
        return other === this || other is LongTable && other.hash == hash && other.values.contentEquals(values)
    }

    override fun hashCode(): Int {
        return hash
    }

    override fun toString(): String {
        return "LongTable(${values.joinToString()})"
    }
}
