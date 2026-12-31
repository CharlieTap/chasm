package io.github.charlietap.chasm.decoder.decoder.type.function

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.result.ResultTypeDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.VectorLengthDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter

internal fun FunctionTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
): Result<Unit, WasmDecodeError> = FunctionTypeDecoder(
    context = context,
    writer = writer,
    vectorLengthDecoder = ::VectorLengthDecoder,
    resultTypeDecoder = ::ResultTypeDecoder,
)

internal inline fun FunctionTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    crossinline vectorLengthDecoder: Decoder<Int>,
    crossinline resultTypeDecoder: ResultTypeDecoder,
): Result<Unit, WasmDecodeError> = binding {

    val parameterCount = vectorLengthDecoder(context).bind()
    writer.parameterCount(parameterCount)
    resultTypeDecoder(context, writer, parameterCount).bind()

    val resultCount = vectorLengthDecoder(context).bind()
    resultTypeDecoder(context, writer, resultCount).bind()
}
