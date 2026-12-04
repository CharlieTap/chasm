package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.memory.init.LinearMemoryLoader
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.exception.InvocationException
import io.github.charlietap.chasm.runtime.ext.data
import io.github.charlietap.chasm.runtime.ext.memory
import io.github.charlietap.chasm.runtime.instance.DataInstance

internal class MemoryInitializer(
    private val values: InstantiationValueResolver,
    private val loader: LinearMemoryLoader,
) {

    @Suppress("TooGenericExceptionCaught")
    fun initialize(
        scope: InstantiationScope,
        reader: DataReader,
    ): Result<Unit, ModuleTrapError> {

        val plan = scope.plan

        for (step in plan.memorySteps) {
            val offset = values.resolve(scope, step.offset).getOrElse { error -> return Err(error) }.toInt()
            val memory = scope.store.memory(scope.instance.memAddresses[step.memory])

            try {
                loader(memory.data, offset, step.size, memory.size) { destination, destinationOffset ->
                    reader.read(plan.payloadStart + step.payloadOffset, step.size, destination, destinationOffset)
                }
            } catch (failure: InvocationException) {
                return Err(failure.error)
            } catch (failure: Exception) {
                return Err(InstantiationError.DataUnavailable(failure.message ?: failure.toString()))
            }

            for (row in step.firstRow until step.firstRow + step.rowCount) {
                scope.store.data(scope.instance.dataAddresses[row]).bytes = DataInstance.EMPTY
            }
        }

        return Ok(Unit)
    }
}
