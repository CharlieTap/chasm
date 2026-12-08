package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.runtime.execution.arrayBytes
import io.github.charlietap.chasm.runtime.execution.maximumArrayLength
import io.github.charlietap.chasm.runtime.store.Store

internal class ManagedAllocator(
    private val store: Store,
) {

    fun newStruct(layout: StructLayout): CompiledStruct {

        chargeAllocation(store, layout.storageLayout.bytes.toLong())

        return layout.storageLayout.newStruct(layout.rtt)
    }

    fun newStorage(
        layout: ArrayLayout,
        length: Int,
    ): Any {

        chargeStorage(layout, length)

        return layout.storageLayout.newStorage(length)
    }

    fun adoptStorage(
        layout: ArrayLayout,
        storage: Any,
    ) {
        chargeStorage(layout, storageLength(storage))
    }

    fun newArray(
        layout: ArrayLayout,
        storage: Any,
    ): ManagedArray {
        return layout.storageLayout.newArray(layout.rtt, storage)
    }

    private fun storageLength(storage: Any): Int {
        return when (storage) {
            is CharArray -> storage.size
            is Array<*> -> storage.size
            is IntArray -> storage.size
            is LongArray -> storage.size
            is ByteArray -> storage.size
            is DoubleArray -> storage.size
            is FloatArray -> storage.size
            else -> throw IllegalArgumentException("${storage.javaClass.simpleName} cannot back an array")
        }
    }

    private fun chargeStorage(
        layout: ArrayLayout,
        length: Int,
    ) {

        require(length >= 0) { "negative array length $length" }

        val shift = layout.storageLayout.element.shift

        checkArrayLengthWithin(length, maximumArrayLength(shift, store.gcHeapLimit))
        chargeAllocation(store, arrayBytes(length, shift))
    }
}
