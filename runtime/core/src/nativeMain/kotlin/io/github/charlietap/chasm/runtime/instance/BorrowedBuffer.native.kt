package io.github.charlietap.chasm.runtime.instance

import io.github.charlietap.chasm.host.UnsafeHostApi
import io.github.charlietap.chasm.runtime.host.PointerHostMemory
import io.github.charlietap.chasm.runtime.memory.LinearMemory
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class, UnsafeHostApi::class)
internal actual fun borrowedBuffer(memory: LinearMemory): Any? {
    return (memory as? PointerHostMemory)?.unsafeBorrowPointer()
}
