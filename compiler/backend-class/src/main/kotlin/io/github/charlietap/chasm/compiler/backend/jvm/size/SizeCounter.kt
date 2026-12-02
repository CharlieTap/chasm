package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import org.objectweb.asm.tree.MethodNode

@InternalChasmApi
interface SizeCounter {
    val limit: Int
    val dispatcherLimit: Int
    val chunkOverhead: Int

    fun total(method: MethodNode): Int

    fun total(
        bytes: Int,
        dexUnits: Int,
    ): Int

    fun exact(
        method: MethodNode,
        bytecodeLength: Int,
    ): Int

    fun describe(size: Int): String
}
