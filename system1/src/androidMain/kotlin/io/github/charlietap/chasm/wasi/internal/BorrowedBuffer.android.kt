package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory.unsafeBorrowMemoryBytes
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.host.UnsafeHostApi
import java.nio.ByteBuffer

@OptIn(UnsafeHostApi::class)
internal actual fun borrowBuffer(memory: Memory): ByteBuffer {
    return ByteBuffer.wrap(unsafeBorrowMemoryBytes(memory)!!)
}
