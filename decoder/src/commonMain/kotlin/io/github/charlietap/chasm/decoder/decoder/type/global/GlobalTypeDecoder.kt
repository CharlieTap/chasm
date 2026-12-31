package io.github.charlietap.chasm.decoder.decoder.type.global

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.MutabilityDecoder
import io.github.charlietap.chasm.decoder.decoder.type.value.ValueTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.table.TypeWord

internal fun GlobalTypeDecoder(
    context: ModuleDecoderContext,
): Result<TypeWord, WasmDecodeError> = GlobalTypeDecoder(
    context = context,
    valueTypeDecoder = ::ValueTypeDecoder,
    mutabilityDecoder = ::MutabilityDecoder,
)

internal inline fun GlobalTypeDecoder(
    context: ModuleDecoderContext,
    crossinline valueTypeDecoder: Decoder<TypeWord>,
    crossinline mutabilityDecoder: Decoder<Mutability>,
): Result<TypeWord, WasmDecodeError> = binding {
    val valueType = valueTypeDecoder(context).bind()
    val mutability = mutabilityDecoder(context).bind()
    if (mutability == Mutability.Var) valueType.mutable() else valueType
}
