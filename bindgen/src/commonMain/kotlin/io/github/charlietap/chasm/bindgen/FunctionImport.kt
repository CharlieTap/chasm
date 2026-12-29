package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
public class FunctionImport(
    public val moduleName: String,
    public val entityName: String,
    public val function: (HostCall) -> Unit,
)

@InternalChasmApi
public expect class HostCall {

    public fun readI32(index: Int): Int

    public fun readI64(index: Int): Long

    public fun readF32(index: Int): Float

    public fun readF64(index: Int): Double

    public fun readReference(index: Int): Any?

    public fun writeI32(
        index: Int,
        value: Int,
    )

    public fun writeI64(
        index: Int,
        value: Long,
    )

    public fun writeF32(
        index: Int,
        value: Float,
    )

    public fun writeF64(
        index: Int,
        value: Double,
    )

    public fun writeReference(
        index: Int,
        value: Any?,
    )
}
