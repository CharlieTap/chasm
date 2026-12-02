package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.dexter.Dexter
import io.github.charlietap.dexter.DexterOptions

internal class DexterFactory(
    private val limits: DexterOptions.() -> Unit,
) {

    fun create(): Dexter {
        return Dexter(limits)
    }
}
