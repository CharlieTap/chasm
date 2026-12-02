package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.FunctionIndex

@InternalChasmApi
interface ShapeLedger {

    fun record(
        function: FunctionIndex,
        event: ShapeEvent,
        size: Int,
    )
}

@InternalChasmApi
enum class ShapeEvent {
    Skipped,
    KeptWhole,
    CompletedOverLimit,
    AbortedAtGuard,
    Refused,
    KeptWithHelperMemory,
    HelperOverLimit,
    Split,
    ChunkCutAgain,
}

@InternalChasmApi
class SilentShapeLedger : ShapeLedger {

    override fun record(
        function: FunctionIndex,
        event: ShapeEvent,
        size: Int,
    ) {
    }
}
