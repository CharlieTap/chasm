package io.github.charlietap.chasm.decoder.decoder.vector

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.decoder.context.ReaderContext
import io.github.charlietap.chasm.decoder.error.ModuleDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError

internal fun VectorLengthDecoder(
    context: ReaderContext,
): Result<Int, WasmDecodeError> {
    val length = context.reader.uint()
    return if (length > Int.MAX_VALUE.toUInt()) {
        Err(ModuleDecodeError.VectorTooLarge(length))
    } else {
        Ok(length.toInt())
    }
}
