package io.github.charlietap.chasm.decoder.decoder.type.vector

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.error.TypeDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.TypeWord

internal fun VectorTypeDecoder(
    context: ModuleDecoderContext,
): Result<TypeWord, WasmDecodeError> = binding {
    val encoded = context.reader.ubyte()
    if (encoded == VECTOR_TYPE_128) {
        TypeWord.number(TypeWord.V128)
    } else {
        Err(TypeDecodeError.InvalidVectorType(encoded)).bind<TypeWord>()
    }
}

internal const val VECTOR_TYPE_128: UByte = 0x7Bu
