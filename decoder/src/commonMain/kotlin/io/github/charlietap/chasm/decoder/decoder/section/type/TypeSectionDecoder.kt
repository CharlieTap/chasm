package io.github.charlietap.chasm.decoder.decoder.section.type

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.recursive.RecursiveTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.VectorLengthDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.section.TypeSection

internal fun TypeSectionDecoder(
    context: ModuleDecoderContext,
): Result<TypeSection, WasmDecodeError> =
    TypeSectionDecoder(
        context = context,
        recursiveTypeDecoder = ::RecursiveTypeDecoder,
        vectorLengthDecoder = ::VectorLengthDecoder,
    )

internal inline fun TypeSectionDecoder(
    context: ModuleDecoderContext,
    crossinline recursiveTypeDecoder: Decoder<Int>,
    crossinline vectorLengthDecoder: Decoder<Int>,
): Result<TypeSection, WasmDecodeError> = binding {

    repeat(vectorLengthDecoder(context).bind()) {
        val _ = recursiveTypeDecoder(context).bind()
    }

    TypeSection(context.types.build())
}
