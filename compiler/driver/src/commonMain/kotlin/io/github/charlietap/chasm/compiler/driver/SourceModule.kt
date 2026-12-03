package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module

@InternalChasmApi
class SourceModule(
    val module: Module,
    val locations: SourceLocations,
    computeHash: () -> String,
) {
    val hash: String by lazy(computeHash)
}

@InternalChasmApi
sealed interface SourceLocations {

    data object Unrecorded : SourceLocations

    class Recorded(
        val instructionOffsets: Array<IntArray>,
    ) : SourceLocations
}
