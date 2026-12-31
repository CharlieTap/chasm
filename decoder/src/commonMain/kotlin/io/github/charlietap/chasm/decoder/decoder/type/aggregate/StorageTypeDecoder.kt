package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.value.NUMBER_TYPE_RANGE
import io.github.charlietap.chasm.decoder.decoder.type.value.REFERENCE_TYPE_RANGE
import io.github.charlietap.chasm.decoder.decoder.type.value.VECTOR_TYPE_RANGE
import io.github.charlietap.chasm.decoder.decoder.type.value.ValueTypeDecoder
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun StorageTypeDecoder(
    context: ModuleDecoderContext,
): Result<TypeWord, WasmDecodeError> =
    StorageTypeDecoder(
        context = context,
        packedTypeDecoder = ::PackedTypeDecoder,
        valueTypeDecoder = ::ValueTypeDecoder,
    )

internal inline fun StorageTypeDecoder(
    context: ModuleDecoderContext,
    crossinline packedTypeDecoder: Decoder<TypeWord>,
    crossinline valueTypeDecoder: Decoder<TypeWord>,
): Result<TypeWord, WasmDecodeError> = binding {
    when (
        val encoded = context.reader
            .peekUByte()
    ) {
        in NUMBER_TYPE_RANGE,
        in VECTOR_TYPE_RANGE,
        in REFERENCE_TYPE_RANGE,
        -> valueTypeDecoder(context).bind()
        in PACKED_TYPE_RANGE -> packedTypeDecoder(context).bind()
        else -> Err(TypeDecodeError.InvalidStorageType(encoded)).bind<TypeWord>()
    }
}
