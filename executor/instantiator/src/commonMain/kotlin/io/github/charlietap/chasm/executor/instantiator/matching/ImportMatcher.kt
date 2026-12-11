package io.github.charlietap.chasm.executor.instantiator.matching

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.executor.instantiator.context.InstantiationContext
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.runtime.instance.Import
import io.github.charlietap.chasm.ast.module.Import as ModuleImport

internal typealias ImportMatcher = (InstantiationContext, List<Import>) -> Result<List<ExternalValue>, ModuleTrapError>

internal fun ImportMatcher(
    context: InstantiationContext,
    imports: List<Import>,
): Result<List<ExternalValue>, ModuleTrapError> =
    ImportMatcher(
        context = context,
        imports = imports,
        descriptorMatcher = ::ImportDescriptorMatcher,
    )

internal inline fun ImportMatcher(
    context: InstantiationContext,
    imports: List<Import>,
    crossinline descriptorMatcher: ImportDescriptorMatcher,
): Result<List<ExternalValue>, ModuleTrapError> = binding {

    val requiredImports = context.module.imports
    val providedImports = imports.groupBy { import -> ImportName(import.moduleName, import.entityName) }
    val missingImports = mutableListOf<ModuleImport>()

    val matched = requiredImports.mapNotNull { requiredImport ->
        val name = ImportName(requiredImport.moduleName.name, requiredImport.entityName.name)
        val match = providedImports[name].orEmpty().firstOrNull { candidate ->
            descriptorMatcher(context, requiredImport.descriptor, candidate.externalValue).bind()
        }
        if (match == null) {
            missingImports.add(requiredImport)
        }
        match?.externalValue
    }

    if (missingImports.isNotEmpty()) {
        Err(InstantiationError.MissingImports(missingImports)).bind()
    }

    matched
}

internal data class ImportName(
    val moduleName: String,
    val entityName: String,
)
