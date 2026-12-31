package io.github.charlietap.chasm.decoder.decoder.type.aggregate

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.vector.VectorLengthDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter
import io.github.charlietap.chasm.type.table.TypeWord

internal fun StructTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
): Result<Unit, WasmDecodeError> =
    StructTypeDecoder(
        context = context,
        writer = writer,
        fieldTypeDecoder = ::FieldTypeDecoder,
        vectorLengthDecoder = ::VectorLengthDecoder,
    )

internal inline fun StructTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    crossinline fieldTypeDecoder: Decoder<TypeWord>,
    crossinline vectorLengthDecoder: Decoder<Int>,
): Result<Unit, WasmDecodeError> = binding {

    repeat(vectorLengthDecoder(context).bind()) {
        writer.type(fieldTypeDecoder(context).bind())
    }
}
