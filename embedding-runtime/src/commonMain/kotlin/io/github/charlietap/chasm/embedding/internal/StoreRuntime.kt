package io.github.charlietap.chasm.embedding.internal

import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.diagnostic.Instantiation
import io.github.charlietap.chasm.embedding.diagnostic.TrapSource
import io.github.charlietap.chasm.embedding.diagnostic.TrapSourceRegistry
import io.github.charlietap.chasm.embedding.diagnostic.executionTrap
import io.github.charlietap.chasm.embedding.diagnostic.instantiationError
import io.github.charlietap.chasm.embedding.diagnostic.invocationError
import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.embedding.error.InstantiationError
import io.github.charlietap.chasm.embedding.error.Trap
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes._engine
import io.github.charlietap.chasm.reference.ExceptionReference
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.ext.data
import io.github.charlietap.chasm.runtime.ext.element
import io.github.charlietap.chasm.runtime.ext.global
import io.github.charlietap.chasm.runtime.ext.table
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.resource.allocation.GlobalAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.HostFunctionAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.MemoryAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TableAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TagAllocator
import io.github.charlietap.chasm.runtime.store.Fuel
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ext.definedType
import io.github.charlietap.chasm.embedding.error.InvocationError as EmbeddingInvocationError
import io.github.charlietap.chasm.runtime.instance.Import as RuntimeImport
import io.github.charlietap.chasm.runtime.store.Store as RuntimeStore

@InternalChasmApi
data class InstantiatedModule(
    val config: RuntimeConfig,
    val instance: ModuleInstance,
)

@InternalChasmApi
class StoreRuntime(
    val store: RuntimeStore,
) {

    private val diagnostics = TrapSourceRegistry()

    fun addFuel(amount: Long) {

        val fuel = meteredFuel()
        require(amount >= 0L) { "Fuel added must be non-negative" }

        fuel.remaining += amount.coerceAtMost(Long.MAX_VALUE - fuel.remaining)
    }

    fun resetFuel() {
        meteredFuel().remaining = 0L
    }

    fun remainingFuel(): Long {
        return meteredFuel().remaining
    }

    fun interrupt(): Boolean {

        val interrupt = store.interrupt
        check(interrupt.enabled) { "Interrupts are not enabled for this store" }

        if (interrupt.depth == 0) {
            return false
        }

        interrupt.requested = true

        return true
    }

    fun function(
        type: FunctionType,
        function: RawHostFunction,
    ): ExternalValue.Function {
        return HostFunctionAllocator(store, type, function)
    }

    fun memory(type: MemoryType): ExternalValue.Memory {

        val limit = store.memoryPageLimit
        require(limit == null || type.limits.min <= limit.toULong()) {
            "the memory starts at ${type.limits.min} pages, above the store's limit of ${store.config.limits.memory.linearMemory}"
        }

        return ExternalValue.Memory(MemoryAllocator(store, type))
    }

    fun global(
        type: GlobalType,
        value: Long,
    ): ExternalValue.Global {
        return ExternalValue.Global(GlobalAllocator(store, type, value))
    }

    fun table(
        type: TableType,
        value: Long,
    ): ExternalValue.Table {

        val limit = store.tableElementLimit
        require(limit == null || type.limits.min <= limit.toULong()) {
            "the table starts at ${type.limits.min} elements, above the store's limit of ${store.config.limits.memory.tables}"
        }

        return ExternalValue.Table(TableAllocator(store, type, value))
    }

    fun tag(type: TagType): ExternalValue.Tag {

        val rtt = store.heap.registerRuntimeType(type.functionType.definedType())

        return ExternalValue.Tag(TagAllocator(store, rtt, type))
    }

    suspend fun instantiate(
        engine: Engine,
        imports: List<Import>,
        installation: ModuleInstallation,
    ): ChasmResult<InstantiatedModule, InstantiationError> {

        imports.forEach { import ->
            require(import.value._engine() === engine) { "the import ${import.moduleName}.${import.entityName} belongs to a different store" }
        }

        if (store.invocationDepth == 0) {
            store.heap.clearPendingException()
        }

        val firstFunctionAddress = store.functions.size
        val runtimeImports = imports.map { import ->
            RuntimeImport(import.moduleName, import.entityName, installation.external(import.value))
        }

        val config = installation.config(store.config)

        return installation.instantiate(config, store, runtimeImports).fold(
            success = { instance ->

                if (config.stacktraces) {
                    diagnostics.register(installation.trapSource(instance))
                }

                ChasmResult.Success(InstantiatedModule(config, instance))
            },
            failure = { error ->
                val instantiation = Instantiation(firstFunctionAddress, installation::trapSource)
                ChasmResult.Error(instantiationError(this, error, instantiation, installation::thrown))
            },
        )
    }

    fun invocationError(
        error: InvocationError,
        thrown: () -> ExceptionReference,
    ): EmbeddingInvocationError {
        return invocationError(this, error, thrown)
    }

    fun trap(error: InvocationError): Trap {
        return executionTrap(this, error)
    }

    fun register(source: TrapSource?) {
        diagnostics.register(source)
    }

    fun trapSource(instance: ModuleInstance): TrapSource? {
        return diagnostics.find(instance)
    }

    fun dropInstance(instance: ModuleInstance) {

        diagnostics.unregister(instance)

        instance.dataAddresses.forEach { address ->
            store.data(address).bytes = ubyteArrayOf()
        }
        instance.dataAddresses.clear()

        instance.elemAddresses.forEach { address ->
            val element = store.element(address)
            element.elements = longArrayOf()
            store.referenceStorage?.release(element)
        }
        instance.elemAddresses.clear()

        instance.exports.clear()
        instance.functionAddresses.clear()

        instance.globalAddresses.forEach { address ->
            val global = store.global(address)
            global.value = 0L
            store.referenceStorage?.release(global)
        }
        instance.globalAddresses.clear()

        instance.memAddresses.clear()

        instance.tableAddresses.forEach { address ->
            val table = store.table(address)
            table.elements = longArrayOf()
            store.referenceStorage?.release(table)
        }
        instance.tableAddresses.clear()

        instance.tagAddresses.clear()
        instance.deallocated = true
    }

    private fun meteredFuel(): Fuel {

        val fuel = store.fuel
        check(fuel.metered) { "Fuel metering is not enabled for this store" }

        return fuel
    }
}
