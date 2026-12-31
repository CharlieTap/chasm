package io.github.charlietap.chasm.decoder.decoder.type.recursive

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.TypeDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.VectorLengthDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError

internal fun RecursiveTypeDecoder(
    context: ModuleDecoderContext,
): Result<Int, WasmDecodeError> =
    RecursiveTypeDecoder(
        context = context,
        subTypeDecoder = ::SubTypeDecoder,
        vectorLengthDecoder = ::VectorLengthDecoder,
    )

internal inline fun RecursiveTypeDecoder(
    context: ModuleDecoderContext,
    crossinline subTypeDecoder: TypeDecoder,
    crossinline vectorLengthDecoder: Decoder<Int>,
): Result<Int, WasmDecodeError> = binding {
    val subTypeCount = when (
        context.reader
            .peekUByte()
    ) {
        MULTIPLE_SUBTYPES_RECURSIVE_TYPE -> {
            context.reader.ubyte() // consume byte
            vectorLengthDecoder(context).bind()
        }
        else -> 1
    }

    val types = context.types
    types.beginRecursiveType(subTypeCount)
    val id = types.canonicalizer.recursiveType(subTypeCount) {
        repeat(subTypeCount) {
            subTypeDecoder(context, this).bind()
            endSubType()
        }
    }
    types.endRecursiveType(id)

    id
}

internal const val MULTIPLE_SUBTYPES_RECURSIVE_TYPE: UByte = 0x4Eu
