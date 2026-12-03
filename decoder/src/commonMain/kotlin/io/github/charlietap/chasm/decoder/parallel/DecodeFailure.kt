package io.github.charlietap.chasm.decoder.parallel

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeException

/** Runs [block], returning the error it failed with. */
internal inline fun failureOf(
    block: () -> Result<Unit, WasmDecodeError>,
): WasmDecodeError? {
    val result = try {
        block()
    } catch (error: WasmDecodeException) {
        Err(error.error)
    }
    return result.getError()
}

internal const val PRELUDE_ORDER = 0

internal const val REMAINDER_ORDER = Int.MAX_VALUE

internal fun bodyOrder(bodyIndex: Int): Int {
    return bodyIndex + 1
}
