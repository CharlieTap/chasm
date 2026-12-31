package io.github.charlietap.chasm.decoder.decoder.type.value

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.CodeBodyDecoderContext
import io.github.charlietap.chasm.decoder.decoder.CodeBodyDecoder
import io.github.charlietap.chasm.decoder.decoder.type.heap.HEAP_TYPE_NO_EXCEPTION
import io.github.charlietap.chasm.decoder.decoder.type.number.NUMBER_TYPE_F64
import io.github.charlietap.chasm.decoder.decoder.type.number.NUMBER_TYPE_I32
import io.github.charlietap.chasm.decoder.decoder.type.number.NumberTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.reference.REFERENCE_TYPE_REF_NULL
import io.github.charlietap.chasm.decoder.decoder.type.reference.ReferenceTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.type.vector.VECTOR_TYPE_128
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun ValueTypeDecoder(
    context: CodeBodyDecoderContext,
): Result<TypeWord, WasmDecodeError> =
    ValueTypeDecoder(
        context = context,
        numberTypeDecoder = ::NumberTypeDecoder,
        referenceTypeDecoder = ::ReferenceTypeDecoder,
    )

internal inline fun ValueTypeDecoder(
    context: CodeBodyDecoderContext,
    crossinline numberTypeDecoder: CodeBodyDecoder<TypeWord>,
    crossinline referenceTypeDecoder: CodeBodyDecoder<TypeWord>,
): Result<TypeWord, WasmDecodeError> = binding {
    when (
        val byte = context.reader
            .peekUByte()
    ) {
        in NUMBER_TYPE_RANGE -> numberTypeDecoder(context).bind()
        in VECTOR_TYPE_RANGE -> {
            context.reader.ubyte() // consume byte
            TypeWord.number(TypeWord.V128)
        }
        in REFERENCE_TYPE_RANGE -> referenceTypeDecoder(context).bind()
        else -> Err(TypeDecodeError.InvalidValueType(byte)).bind<TypeWord>()
    }
}

internal val NUMBER_TYPE_RANGE = NUMBER_TYPE_F64..NUMBER_TYPE_I32
internal val VECTOR_TYPE_RANGE = VECTOR_TYPE_128..VECTOR_TYPE_128
internal val REFERENCE_TYPE_RANGE = REFERENCE_TYPE_REF_NULL..HEAP_TYPE_NO_EXCEPTION
