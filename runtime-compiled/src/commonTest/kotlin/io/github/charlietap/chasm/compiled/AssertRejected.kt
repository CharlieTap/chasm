package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal inline fun <reified E : CompiledModuleError> assertRejected(
    reason: String,
    result: ChasmResult<*, CompiledModuleError>,
) {

    val error = assertIs<E>(assertIs<ChasmResult.Error<CompiledModuleError>>(result).error)

    assertEquals("Compiled module rejected: $reason", error.message)
}
