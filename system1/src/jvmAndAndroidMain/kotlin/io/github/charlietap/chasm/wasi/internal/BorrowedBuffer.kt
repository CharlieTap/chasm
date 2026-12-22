package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.shapes.Memory
import java.nio.ByteBuffer

internal expect fun borrowBuffer(memory: Memory): ByteBuffer
