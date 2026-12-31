package io.github.charlietap.chasm.decoder.decoder.type.heap

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.CodeBodyDecoderContext
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun HeapTypeDecoder(
    context: CodeBodyDecoderContext,
): Result<TypeWord, WasmDecodeError> =
    HeapTypeDecoder(
        context = context,
        abstractHeapTypeDecoder = ::AbstractHeapTypeDecoder,
    )

internal inline fun HeapTypeDecoder(
    context: CodeBodyDecoderContext,
    crossinline abstractHeapTypeDecoder: CodeBodyDecoder<TypeWord>,
): Result<TypeWord, WasmDecodeError> = binding {
    when (
        context.reader
            .peekUByte()
    ) {
        in ABSTRACT_HEAP_TYPE_RANGE -> {
            abstractHeapTypeDecoder(context).bind()
        }
        else -> {
            val typeIndex = context.reader.s33()
            val id = if (typeIndex in 0..Int.MAX_VALUE) context.types.id(typeIndex.toInt()) else TypeWord.UNKNOWN_ID
            TypeWord.concrete(id, nullable = false)
        }
    }
}

internal val ABSTRACT_HEAP_TYPE_RANGE = HEAP_TYPE_EXCEPTION..HEAP_TYPE_NO_EXCEPTION
