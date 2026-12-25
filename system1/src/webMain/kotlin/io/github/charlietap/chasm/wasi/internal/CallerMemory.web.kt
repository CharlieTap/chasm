package io.github.charlietap.chasm.wasi.internal

internal actual class CallerMemory {

    var view = DataView(emptyBuffer())
    var bytes = Uint8Array(0)
    var words = Int32Array(emptyBuffer(), 0, 0)
    var size = 0
    var guard: MemoryGuard? = null
}
