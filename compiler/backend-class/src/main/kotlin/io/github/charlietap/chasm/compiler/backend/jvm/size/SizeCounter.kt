package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
interface SizeCounter {
    val limit: Int
    val dispatcherLimit: Int
    val chunkOverhead: Int

    fun total(
        bytes: Int,
        dexUnits: Int,
    ): Int

    fun describe(size: Int): String
}
