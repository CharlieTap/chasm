package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.store.Store

internal class StoreObjectOwner(
    private val store: Store,
    private val types: GcTypes,
) : GuestObjectOwner {

    override fun owns(reference: Any): Boolean {
        return when (reference) {
            is CompiledStruct, is CompiledArray -> types.type(reference) >= 0
            is WasmException -> reference.store === store
            is I31Reference -> true
            else -> false
        }
    }
}
