package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class CanonicalFunctionType(
    val parameters: CanonicalResultType,
    val results: CanonicalResultType,
) {

    fun holdsReferences(): Boolean {
        return parameters.any { type -> type.isReference } || results.any { type -> type.isReference }
    }
}
