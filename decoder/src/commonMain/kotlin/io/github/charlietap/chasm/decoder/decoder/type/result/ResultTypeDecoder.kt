package io.github.charlietap.chasm.decoder.decoder.type.result

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.context.ModuleDecoderContext
import io.github.charlietap.chasm.decoder.decoder.Decoder
import io.github.charlietap.chasm.decoder.decoder.type.value.ValueTypeDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter
import io.github.charlietap.chasm.type.table.TypeWord

internal typealias ResultTypeDecoder = (ModuleDecoderContext, RecursiveTypeWriter, Int) -> Result<Unit, WasmDecodeError>

internal fun ResultTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    count: Int,
): Result<Unit, WasmDecodeError> = ResultTypeDecoder(
    context = context,
    writer = writer,
    count = count,
    valueTypeDecoder = ::ValueTypeDecoder,
)

internal inline fun ResultTypeDecoder(
    context: ModuleDecoderContext,
    writer: RecursiveTypeWriter,
    count: Int,
    crossinline valueTypeDecoder: Decoder<TypeWord>,
): Result<Unit, WasmDecodeError> = binding {
    repeat(count) {
        writer.type(valueTypeDecoder(context).bind())
    }
}
