package io.github.charlietap.chasm.decoder.decoder.type.reference

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.CodeBodyDecoderContext
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.decoder.type.heap.AbstractHeapTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.heap.HeapTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun ReferenceTypeDecoder(
    context: CodeBodyDecoderContext,
): Result<TypeWord, WasmDecodeError> =
    ReferenceTypeDecoder(
        context = context,
        heapTypeDecoder = ::HeapTypeDecoder,
        abstractHeapTypeDecoder = ::AbstractHeapTypeDecoder,
    )

internal inline fun ReferenceTypeDecoder(
    context: CodeBodyDecoderContext,
    crossinline heapTypeDecoder: CodeBodyDecoder<TypeWord>,
    crossinline abstractHeapTypeDecoder: CodeBodyDecoder<TypeWord>,
): Result<TypeWord, WasmDecodeError> = binding {
    when (
        context.reader
            .peekUByte()
    ) {
        REFERENCE_TYPE_REF -> {
            context.reader.ubyte() // consume byte
            heapTypeDecoder(context).bind()
        }
        REFERENCE_TYPE_REF_NULL -> {
            context.reader.ubyte() // consume byte
            heapTypeDecoder(context).bind().nullable()
        }
        else -> abstractHeapTypeDecoder(context).bind().nullable()
    }
}

internal const val REFERENCE_TYPE_REF_NULL: UByte = 0x63u
internal const val REFERENCE_TYPE_REF: UByte = 0x64u
