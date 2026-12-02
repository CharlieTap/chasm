package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.jvm.abi.HOTSPOT_METHOD_BYTES
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES
import org.objectweb.asm.tree.MethodNode

@InternalChasmApi
data class BytecodeSizeCounter(
    override val limit: Int = HOTSPOT_METHOD_BYTES,
) : SizeCounter {

    init {
        require(limit in 1..MAX_SHORT_BRANCH_METHOD_BYTES) { "a method size limit of $limit bytes is outside 1..$MAX_SHORT_BRANCH_METHOD_BYTES" }
    }

    override val dispatcherLimit: Int = MAX_SHORT_BRANCH_METHOD_BYTES

    override val chunkOverhead: Int = 512

    override fun total(method: MethodNode): Int {

        var bytes = 0
        method.instructions.forEach { instruction -> bytes += maximumLength(instruction) }

        return bytes
    }

    override fun total(
        bytes: Int,
        dexUnits: Int,
    ): Int {
        return bytes
    }

    override fun exact(
        method: MethodNode,
        bytecodeLength: Int,
    ): Int {
        return bytecodeLength
    }

    override fun describe(size: Int): String {
        return "$size bytes"
    }
}
