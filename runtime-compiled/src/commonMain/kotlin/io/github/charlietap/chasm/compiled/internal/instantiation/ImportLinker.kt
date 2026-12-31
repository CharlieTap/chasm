package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.addFunctionAddress
import io.github.charlietap.chasm.runtime.ext.addGlobalAddress
import io.github.charlietap.chasm.runtime.ext.addMemoryAddress
import io.github.charlietap.chasm.runtime.ext.addTableAddress
import io.github.charlietap.chasm.runtime.ext.addTagAddress
import io.github.charlietap.chasm.runtime.ext.function
import io.github.charlietap.chasm.runtime.ext.global
import io.github.charlietap.chasm.runtime.ext.memory
import io.github.charlietap.chasm.runtime.ext.table
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.table.ImportTypeMatcher
import io.github.charlietap.chasm.ast.module.Import as ModuleImport
import io.github.charlietap.chasm.runtime.instance.Import as RuntimeImport

internal class ImportLinker {

    fun link(
        scope: InstantiationScope,
        imports: List<RuntimeImport>,
    ): Result<Unit, ModuleTrapError> {

        val provided = HashMap<ImportName, MutableList<RuntimeImport>>()
        imports.forEach { import ->
            provided.getOrPut(ImportName(import.moduleName, import.entityName)) { ArrayList() } += import
        }

        val missing = ArrayList<ModuleImport>()
        val matched = ArrayList<ExternalValue>(scope.declared.imports.size)

        for (required in scope.declared.imports) {
            val candidates = provided[ImportName(required.moduleName, required.entityName)].orEmpty()
            val match = candidates.firstOrNull { candidate -> matches(scope, required, candidate.externalValue) }?.externalValue

            if (match == null) {
                missing += missingImport(required)
            } else {
                matched += match
            }
        }

        if (missing.isNotEmpty()) {
            return Err(InstantiationError.MissingImports(missing))
        }

        matched.forEach { value ->
            when (value) {
                is ExternalValue.Function -> scope.instance.addFunctionAddress(value.address)
                is ExternalValue.Table -> scope.instance.addTableAddress(value.address)
                is ExternalValue.Memory -> scope.instance.addMemoryAddress(value.address)
                is ExternalValue.Global -> scope.instance.addGlobalAddress(value.address)
                is ExternalValue.Tag -> scope.instance.addTagAddress(value.address)
            }
        }

        return Ok(Unit)
    }

    private fun matches(
        scope: InstantiationScope,
        required: ImportRow,
        value: ExternalValue,
    ): Boolean {

        val store = scope.store
        val types = scope.instance.types
        val matcher = ImportTypeMatcher(store.types)

        return when (required) {
            is ImportRow.Function -> {
                value is ExternalValue.Function &&
                    matcher.function(store.function(value.address).rtt, types.rtt(required.type))
            }
            is ImportRow.Table -> {
                value is ExternalValue.Table &&
                    matcher.table(store.table(value.address).type, types.instantiate(required.type))
            }
            is ImportRow.Memory -> {
                value is ExternalValue.Memory &&
                    matcher.memory(store.memory(value.address).type, required.type)
            }
            is ImportRow.Global -> {
                value is ExternalValue.Global &&
                    matcher.global(store.global(value.address).type, types.instantiate(required.type))
            }
            is ImportRow.Tag -> {
                value is ExternalValue.Tag &&
                    matcher.tag(store.heap.tag(value.address).rtt, types.rtt(required.type))
            }
        }
    }

    private fun missingImport(required: ImportRow): ModuleImport {

        val descriptor = when (required) {
            is ImportRow.Function -> ModuleImport.Descriptor.Function(Index.TypeIndex(required.type.toUInt()))
            is ImportRow.Table -> ModuleImport.Descriptor.Table(required.type)
            is ImportRow.Memory -> ModuleImport.Descriptor.Memory(required.type)
            is ImportRow.Global -> ModuleImport.Descriptor.Global(required.type)
            is ImportRow.Tag -> ModuleImport.Descriptor.Tag(ModuleTagType(TagType.Attribute.Exception, Index.TypeIndex(required.type.toUInt())))
        }

        return ModuleImport(NameValue(required.moduleName), NameValue(required.entityName), descriptor)
    }

    private data class ImportName(
        val moduleName: String,
        val entityName: String,
    )
}
