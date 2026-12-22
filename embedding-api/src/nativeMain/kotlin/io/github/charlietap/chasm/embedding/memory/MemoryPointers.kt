package io.github.charlietap.chasm.embedding.memory

import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.host.UnsafeHostApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
@Suppress("UNCHECKED_CAST")
@UnsafeHostApi
fun unsafeBorrowMemoryPointer(memory: Memory): CPointer<ByteVar>? {
    return memory.engine.unsafeBorrowMemory(memory) as? CPointer<ByteVar>
}
