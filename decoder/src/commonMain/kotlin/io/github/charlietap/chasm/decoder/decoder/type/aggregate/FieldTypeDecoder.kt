package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.MutabilityDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.table.TypeWord

internal fun FieldTypeDecoder(
    context: ModuleDecoderContext,
): Result<TypeWord, WasmDecodeError> =
    FieldTypeDecoder(
        context = context,
        storageTypeDecoder = ::StorageTypeDecoder,
        mutabilityDecoder = ::MutabilityDecoder,
    )

internal inline fun FieldTypeDecoder(
    context: ModuleDecoderContext,
    crossinline storageTypeDecoder: Decoder<TypeWord>,
    crossinline mutabilityDecoder: Decoder<Mutability>,
): Result<TypeWord, WasmDecodeError> = binding {
    val storageType = storageTypeDecoder(context).bind()
    val mutability = mutabilityDecoder(context).bind()

    if (mutability == Mutability.Var) storageType.mutable() else storageType
}
