package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.addDataAddress
import io.github.charlietap.chasm.runtime.ext.addElementAddress
import io.github.charlietap.chasm.runtime.ext.addGlobalAddress
import io.github.charlietap.chasm.runtime.ext.addMemoryAddress
import io.github.charlietap.chasm.runtime.ext.addTableAddress
import io.github.charlietap.chasm.runtime.ext.addTagAddress
import io.github.charlietap.chasm.runtime.instance.DataInstance
import io.github.charlietap.chasm.runtime.instance.ElementInstance
import io.github.charlietap.chasm.runtime.resource.allocation.GlobalAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.MemoryAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TableAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TagAllocator
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ext.functionType

internal class ContentAllocator(
    private val values: InstantiationValueResolver,
    private val tableAllocator: TableAllocator,
    private val memoryAllocator: MemoryAllocator,
    private val tagAllocator: TagAllocator,
    private val globalAllocator: GlobalAllocator,
) {

    fun tableValues(scope: InstantiationScope): Result<LongArray, ModuleTrapError> {

        val tables = scope.plan.tables
        val initial = LongArray(tables.size)

        for (index in tables.indices) {
            initial[index] = values.resolve(scope, tables[index].initial).getOrElse { error -> return Err(error) }
        }

        return Ok(initial)
    }

    @OptIn(ExperimentalUnsignedTypes::class)
    fun allocate(
        scope: InstantiationScope,
        tableValues: LongArray,
        data: Array<ByteArray>,
    ): Result<Unit, ModuleTrapError> {

        val plan = scope.plan
        val store = scope.store
        val instance = scope.instance

        plan.tables.forEachIndexed { index, table ->
            instance.addTableAddress(tableAllocator(store, scope.types.resolve(table.type), tableValues[index]))
        }

        plan.memories.forEach { memory ->
            instance.addMemoryAddress(memoryAllocator(store, memory))
        }

        plan.tags.forEach { typeIndex ->
            val functionType = checkNotNull(scope.declared.types.definedTypes[typeIndex].functionType())
            val type = scope.types.resolve(TagType(TagType.Attribute.Exception, typeIndex, functionType))
            instance.addTagAddress(tagAllocator(store, scope.runtimeTypes[type.typeIndex], type))
        }

        val globalTypes = plan.globals.types.map { type -> scope.types.resolve(type) }
        for (global in plan.globals.rows) {
            val value = values.resolve(scope, global.initial).getOrElse { error -> return Err(error) }
            instance.addGlobalAddress(globalAllocator(store, globalTypes[global.type], value))
        }

        for (element in plan.elements) {
            val references = LongArray(element.items.size)
            for (position in references.indices) {
                references[position] = values.resolve(scope, element.items[position]).getOrElse { error -> return Err(error) }
            }

            store.elements.add(ElementInstance(scope.types.resolve(element.type), references))
            instance.addElementAddress(Address.Element(store.elements.size - 1))
        }

        data.forEach { bytes ->
            store.data.add(DataInstance(bytes.asUByteArray()))
            instance.addDataAddress(Address.Data(store.data.size - 1))
        }

        return Ok(Unit)
    }
}
