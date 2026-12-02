package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import org.objectweb.asm.Label
import org.objectweb.asm.tree.MethodNode

@InternalChasmApi
interface SizeCounter {
    val limit: Int
    val dispatcherLimit: Int
    val chunkOverhead: Int

    fun total(method: MethodNode): Int

    fun count(
        method: MethodNode,
        positions: Int,
        placement: (Int) -> Label,
    ): CountedSize

    fun exact(
        method: MethodNode,
        bytecodeLength: Int,
    ): Int

    fun describe(size: Int): String
}

@InternalChasmApi
class CountedSize(
    val total: Int,
    val before: IntArray,
)
