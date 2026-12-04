package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError

internal class ReferencedDataReader {

    @Suppress("TooGenericExceptionCaught")
    fun read(
        plan: InstantiationPlan,
        reader: DataReader,
    ): Result<Array<ByteArray>, ModuleTrapError> {
        return try {
            Ok(
                Array(plan.data.size) { ordinal ->
                    val row = plan.data[ordinal]
                    reader.read(plan.payloadStart + row.payloadOffset, row.size)
                },
            )
        } catch (failure: Exception) {
            Err(InstantiationError.DataUnavailable(failure.message ?: failure.toString()))
        }
    }
}
