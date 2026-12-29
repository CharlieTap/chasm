package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.system1.WasiConfig

@InternalChasmApi
public expect suspend fun <T> instantiate(
    binary: ByteArray,
    imports: List<FunctionImport>,
    wasiConfig: WasiConfig?,
    stacktraces: Boolean,
    created: (ModuleInstance) -> T,
): T

@InternalChasmApi
public expect class ModuleInstance {

    public val exitCode: Int?

    public fun function(
        name: String,
        resultCount: Int = 1,
    ): UnboxedCall

    public fun global(name: String): Global

    public fun memory(name: String): Memory
}

@InternalChasmApi
public expect class UnboxedCall {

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

    public fun invoke()

    public fun readI32(index: Int): Int

    public fun readI64(index: Int): Long

    public fun readF32(index: Int): Float

    public fun readF64(index: Int): Double

    public fun readReference(index: Int): Any?
}

@InternalChasmApi
public expect class Global {

    public fun readI32(): Int

    public fun readI64(): Long

    public fun readF32(): Float

    public fun readF64(): Double

    public fun writeI32(value: Int)

    public fun writeI64(value: Long)

    public fun writeF32(value: Float)

    public fun writeF64(value: Double)
}
