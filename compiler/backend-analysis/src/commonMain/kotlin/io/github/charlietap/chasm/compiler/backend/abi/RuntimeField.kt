package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
data class RuntimeField(
    val owner: String,
    val name: String,
    val descriptor: String,
) {
    val ownerInternalName: String = internalName(owner)
}
