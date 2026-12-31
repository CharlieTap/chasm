package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Importable
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.Table
import io.github.charlietap.chasm.embedding.shapes.Tag
import io.github.charlietap.chasm.embedding.shapes._engine
import io.github.charlietap.chasm.embedding.shapes._function
import io.github.charlietap.chasm.embedding.shapes._global
import io.github.charlietap.chasm.embedding.shapes._instance
import io.github.charlietap.chasm.embedding.shapes._memory
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes._table
import io.github.charlietap.chasm.embedding.shapes._tag
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.runtime.instance.MemoryInstance
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.type.TagType

internal interface EngineHandles {

    fun function(address: Address.Function): Function

    fun memory(address: Address.Memory): Memory

    fun global(address: Address.Global): Global

    fun table(address: Address.Table): Table

    fun tag(address: Address.Tag): Tag

    fun context(
        module: ModuleInstance,
        config: RuntimeConfig,
    ): InterpreterModuleContext

    fun interpreterInstance(instance: Instance): InterpreterInstance

    fun external(importable: Importable): ExternalValue

    fun functionAddress(function: Function): Address.Function

    fun memoryInstance(memory: Memory): MemoryInstance

    fun globalPayload(global: Global): GlobalPayload

    fun tablePayload(table: Table): TablePayload

    fun tagAddress(tag: Tag): Address.Tag
}

internal class InterpreterHandles(
    private val binding: EngineBinding,
    private val store: StoreRuntime,
) : EngineHandles {

    private val publicTypes = store.store.types.publicTypes

    override fun function(address: Address.Function): Function {
        return _function(binding.engine, ExternalValue.Function(address), publicTypes.functionType(store.store.functions[address.address].rtt.value), null)
    }

    override fun memory(address: Address.Memory): Memory {

        val instance = store.store.memories[address.address]

        return _memory(binding.engine, MemoryPayload(ExternalValue.Memory(address), instance), instance.type)
    }

    override fun global(address: Address.Global): Global {

        val instance = store.store.globals[address.address]

        return _global(binding.engine, GlobalPayload(ExternalValue.Global(address), instance), publicTypes.globalType(instance.type))
    }

    override fun table(address: Address.Table): Table {

        val instance = store.store.tables[address.address]

        return _table(binding.engine, TablePayload(ExternalValue.Table(address), instance), publicTypes.tableType(instance.type))
    }

    override fun tag(address: Address.Tag): Tag {

        val type = publicTypes.definedType(store.store.heap.tag(address).rtt.value)

        return _tag(binding.engine, ExternalValue.Tag(address), TagType(TagType.Attribute.Exception, type))
    }

    override fun context(
        module: ModuleInstance,
        config: RuntimeConfig,
    ): InterpreterModuleContext {

        val existing = module.compiledInstance as? InterpreterModuleContext
        if (existing != null) {
            return existing
        }

        val interpreterInstance = InterpreterInstance(module, config, this)
        val context = InterpreterModuleContext(_instance(binding.engine, interpreterInstance), interpreterInstance)
        module.compiledInstance = context

        return context
    }

    override fun interpreterInstance(instance: Instance): InterpreterInstance {

        require(instance._engine() === binding.engine) { "the instance belongs to a different store" }

        return instance._payload() as InterpreterInstance
    }

    override fun external(importable: Importable): ExternalValue {

        val payload = payload(importable)

        return if (payload is InstancePayload) {
            payload.external
        } else {
            payload as ExternalValue
        }
    }

    override fun functionAddress(function: Function): Address.Function {
        return (payload(function) as ExternalValue.Function).address
    }

    override fun memoryInstance(memory: Memory): MemoryInstance {
        return (payload(memory) as MemoryPayload).instance
    }

    override fun globalPayload(global: Global): GlobalPayload {
        return payload(global) as GlobalPayload
    }

    override fun tablePayload(table: Table): TablePayload {
        return payload(table) as TablePayload
    }

    override fun tagAddress(tag: Tag): Address.Tag {
        return (payload(tag) as ExternalValue.Tag).address
    }

    private fun payload(importable: Importable): Any {

        require(importable._engine() === binding.engine) { "the handle belongs to a different store" }

        return importable._payload()
    }
}
