package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.compiled.format.NULL_FUNCTION
import io.github.charlietap.chasm.compiled.format.TableStep
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.element
import io.github.charlietap.chasm.runtime.ext.table
import io.github.charlietap.chasm.runtime.instance.ElementInstance

internal class TableInitializer(
    private val values: InstantiationValueResolver,
) {

    fun initialize(
        scope: InstantiationScope,
        managed: ManagedStore,
    ): Result<Unit, ModuleTrapError> {

        val store = scope.store
        val instance = scope.instance

        for (step in scope.plan.tableSteps) {
            when (step) {
                is TableStep.FillFunctions -> {
                    val offset = values.resolve(scope, step.offset).getOrElse { error -> return Err(error) }.toInt()
                    val elements = managed.referenceTable(store.table(instance.tableAddresses[step.table])).elements
                    if (offset < 0 || offset > elements.size - step.functions.size) {
                        return Err(InvocationError.TableOperationOutOfBounds)
                    }

                    step.functions.forEachIndexed { position, function ->
                        elements[offset + position] = if (function == NULL_FUNCTION) {
                            null
                        } else {
                            managed.functions.at(instance.functionAddresses[function].address)
                        }
                    }
                }
                is TableStep.CopyElement -> {
                    val offset = values.resolve(scope, step.offset).getOrElse { error -> return Err(error) }.toInt()
                    val table = store.table(instance.tableAddresses[step.table])
                    val element = store.element(instance.elemAddresses[step.element])
                    val count = scope.plan.elements[step.element].items.size
                    if (offset < 0 || offset > managed.referenceTable(table).elements.size - count) {
                        return Err(InvocationError.TableOperationOutOfBounds)
                    }

                    managed.initializeTable(table, element, offset, count)
                    drop(managed, element)
                }
                is TableStep.DropElement -> drop(managed, store.element(instance.elemAddresses[step.element]))
            }
        }

        return Ok(Unit)
    }

    private fun drop(
        managed: ManagedStore,
        element: ElementInstance,
    ) {
        element.elements = longArrayOf()
        managed.dropElement(element)
    }
}
