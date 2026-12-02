package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class EmissionFacts(
    bindingCount: Int,
) {

    val used = UsedBindings(bindingCount)

    var embedsByteArrayBase = false
        private set

    fun use(field: BoundField) {
        used.use(field)
    }

    fun embedByteArrayBase() {
        embedsByteArrayBase = true
    }

    fun merge(other: EmissionFacts) {
        used.merge(other.used)
        if (other.embedsByteArrayBase) {
            embedsByteArrayBase = true
        }
    }
}
