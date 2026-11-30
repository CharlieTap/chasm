package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.reference.I31Reference

internal class OwnerOfEveryGuestObject : GuestObjectOwner {

    override fun owns(reference: Any): Boolean {
        return reference is CompiledStruct || reference is CompiledArray || reference is WasmException || reference is I31Reference
    }
}
