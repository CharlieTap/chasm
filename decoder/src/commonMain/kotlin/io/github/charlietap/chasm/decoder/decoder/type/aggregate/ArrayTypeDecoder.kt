package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter
import io.github.charlietap.chasm.type.table.TypeWord

internal fun ArrayTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
): Result<Unit, WasmDecodeError> =
    ArrayTypeDecoder(
        context = context,
        writer = writer,
        fieldTypeDecoder = ::FieldTypeDecoder,
    )

internal inline fun ArrayTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    crossinline fieldTypeDecoder: Decoder<TypeWord>,
): Result<Unit, WasmDecodeError> = binding {

    writer.type(fieldTypeDecoder(context).bind())
}
