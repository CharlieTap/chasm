package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.embedding.compiled.internal.runStartFunction
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.executor.invoker.FunctionInvoker
import io.github.charlietap.chasm.memory.init.LinearMemoryLoader
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.resource.allocation.GlobalAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.MemoryAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TableAllocator
import io.github.charlietap.chasm.runtime.resource.allocation.TagAllocator
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import io.github.charlietap.chasm.runtime.instance.Import as RuntimeImport

internal fun compiledModuleInstantiator(): CompiledModuleInstantiator {

    val values = InstantiationValueResolver(::ConstantExpressionEvaluator)

    return CompiledModuleInstantiator(
        checks = InstantiationChecks(),
        referencedData = ReferencedDataReader(),
        linker = ImportLinker(),
        functions = FunctionAllocator(),
        contents = ContentAllocator(values, ::TableAllocator, ::MemoryAllocator, ::TagAllocator, ::GlobalAllocator),
        exports = ExportAllocator(),
        tables = TableInitializer(values),
        memories = MemoryInitializer(values, ::LinearMemoryLoader),
        startInvoker = ::runStartFunction,
    )
}

internal class CompiledModuleInstantiator(
    private val checks: InstantiationChecks,
    private val referencedData: ReferencedDataReader,
    private val linker: ImportLinker,
    private val functions: FunctionAllocator,
    private val contents: ContentAllocator,
    private val exports: ExportAllocator,
    private val tables: TableInitializer,
    private val memories: MemoryInitializer,
    private val startInvoker: FunctionInvoker,
) {

    fun instantiate(
        config: RuntimeConfig,
        store: Store,
        managed: ManagedStore,
        payload: CompiledModulePayload,
        imports: List<RuntimeImport>,
        installCode: (ModuleInstance, RuntimeTypeMap) -> Result<Unit, ModuleTrapError>,
    ): Result<ModuleInstance, ModuleTrapError> {
        return try {
            started(config, store, managed, payload, imports, installCode)
        } catch (failure: MalformedModuleTableException) {
            Err(InstantiationError.DataUnavailable("the module table is malformed: ${failure.reason}"))
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun started(
        config: RuntimeConfig,
        store: Store,
        managed: ManagedStore,
        payload: CompiledModulePayload,
        imports: List<RuntimeImport>,
        installCode: (ModuleInstance, RuntimeTypeMap) -> Result<Unit, ModuleTrapError>,
    ): Result<ModuleInstance, ModuleTrapError> {

        val plan = payload.plan
        checks.check(store, plan).getOrElse { error -> return Err(error) }

        val reader = try {
            payload.data.open()
        } catch (unavailable: Exception) {
            return Err(InstantiationError.DataUnavailable(unavailable.message ?: unavailable.toString()))
        }

        val instance = reader.use { opened ->
            initialized(config, store, managed, payload, imports, installCode, opened).getOrElse { error -> return Err(error) }
        }

        val start = plan.startFunction
        if (start != null) {
            startInvoker(config, store, instance, instance.functionAddresses[start], emptyList()).getOrElse { error -> return Err(error) }
        }

        return Ok(instance)
    }

    private fun initialized(
        config: RuntimeConfig,
        store: Store,
        managed: ManagedStore,
        payload: CompiledModulePayload,
        imports: List<RuntimeImport>,
        installCode: (ModuleInstance, RuntimeTypeMap) -> Result<Unit, ModuleTrapError>,
        reader: DataReader,
    ): Result<ModuleInstance, ModuleTrapError> {

        val plan = payload.plan
        val data = referencedData.read(plan, reader).getOrElse { error -> return Err(error) }

        val runtimeTypes = store.heap.registerRuntimeTypes(payload.declared.types.definedTypes)
        val instance = ModuleInstance(runtimeTypes)
        val scope = InstantiationScope(config, store, instance, runtimeTypes, payload.declared, plan, payload.types)

        linker.link(scope, imports).getOrElse { error -> return Err(error) }
        functions.allocate(scope).getOrElse { error -> return Err(error) }

        val tableValues = contents.tableValues(scope).getOrElse { error -> return Err(error) }
        contents.allocate(scope, tableValues, data).getOrElse { error -> return Err(error) }
        installCode(instance, runtimeTypes).getOrElse { error -> return Err(error) }
        exports.allocate(scope)

        tables.initialize(scope, managed).getOrElse { error -> return Err(error) }
        memories.initialize(scope, reader).getOrElse { error -> return Err(error) }

        return Ok(instance)
    }
}
