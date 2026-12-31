package io.github.charlietap.chasm.decoder.decoder.section.memory

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Memory
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.memory.MemoryTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.MemoryType

internal fun MemoryDecoder(
    context: ModuleDecoderContext,
): Result<Memory, WasmDecodeError> = MemoryDecoder(
    context = context,
    memoryTypeDecoder = ::MemoryTypeDecoder,
)

internal inline fun MemoryDecoder(
    context: ModuleDecoderContext,
    crossinline memoryTypeDecoder: Decoder<MemoryType>,
): Result<Memory, WasmDecodeError> = binding {

    val type = memoryTypeDecoder(context).bind()

    val index = context.importCounts.memories + context.index
    val memoryIndex = Index.MemoryIndex(index.toUInt())

    Memory(memoryIndex, type)
}
