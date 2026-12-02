package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.jvm.abi.HOTSPOT_METHOD_BYTES
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES
import org.objectweb.asm.Label
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import java.util.IdentityHashMap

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

    override fun count(
        method: MethodNode,
        positions: Int,
        placement: (Int) -> Label,
    ): CountedSize {

        val bytesAt = IdentityHashMap<LabelNode, Int>()
        var bytes = 0
        method.instructions.forEach { instruction ->
            if (instruction is LabelNode) {
                bytesAt[instruction] = bytes
            }
            bytes += maximumLength(instruction)
        }

        return CountedSize(bytes, IntArray(positions + 1) { position -> bytesAt.getValue(placement(position).info as LabelNode) })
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
