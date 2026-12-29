package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.NameAllocator
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.type.FunctionType

internal class ImportGroupFactory(
    private val functionFactory: FunctionFactory = FunctionFactory(),
    private val classNameFormatter: ClassNameFormatter = ClassNameFormatter(),
) {
    operator fun invoke(
        info: ModuleInfo,
        options: BindingOptions,
        types: MutableMap<String, GeneratedType>,
        logger: BindgenLogger,
    ): List<ImportGroup> {

        val definitions = info.imports.filterNot { definition ->
            options.wasi is WasiLinking.Automatic && definition.moduleName == WASI_PREVIEW1_MODULE_NAME
        }
        val descriptions = unambiguousDescriptions(definitions, options.imports, logger).groupBy(WasmFunction::name)
        val functions = definitions
            .groupBy { definition -> definition.moduleName to definition.entityName }
            .values
            .mapNotNull { sameName -> importFunction(sameName, descriptions, types, logger) }

        return distinctSignatures(prefixSharedNames(groups(functions, options.interfaceName)), logger)
    }

    private fun unambiguousDescriptions(
        definitions: List<ImportDefinition>,
        descriptions: List<WasmFunction>,
        logger: BindgenLogger,
    ): List<WasmFunction> {

        val moduleNames = definitions.groupBy(ImportDefinition::entityName, ImportDefinition::moduleName)

        return descriptions.filter { description ->

            val modules = moduleNames[description.name].orEmpty().distinct()
            val ambiguous = description.moduleName == null && modules.size > 1
            if (ambiguous) {
                logger.error(
                    "Failed to match the description of import ${description.name} because ${modules.joinToString(" and ")} " +
                        "both import a function with that name. Set module on the description",
                )
            }

            !ambiguous
        }
    }

    private fun importFunction(
        sameName: List<ImportDefinition>,
        descriptions: Map<String, List<WasmFunction>>,
        types: MutableMap<String, GeneratedType>,
        logger: BindgenLogger,
    ): ImportFunction? {

        val definition = sameName.first()
        val moduleName = definition.moduleName
        val entityName = definition.entityName

        return try {
            val description = descriptions[entityName].orEmpty().firstOrNull { description ->
                (description.moduleName ?: moduleName) == moduleName
            }
            description?.let(::checkSupported)
            ImportFunction(
                moduleName = moduleName,
                function = functionFactory(
                    name = entityName,
                    type = functionType(sameName),
                    types = types,
                    function = description,
                    nameData = null,
                ),
            )
        } catch (exception: Exception) {
            logger.error("Failed to generate import $moduleName.$entityName because ${exception.message}")
            null
        }
    }

    private fun functionType(sameName: List<ImportDefinition>): FunctionType {

        val types = sameName.map(ImportDefinition::type).distinct()
        check(types.size == 1) { "the module imports it with ${types.size} different types" }

        return when (val type = types.single()) {
            is ExternalType.Function -> type.functionType
            is ExternalType.Global -> error("imported globals are not supported")
            is ExternalType.Memory -> error("imported memories are not supported")
            is ExternalType.Table -> error("imported tables are not supported")
            is ExternalType.Tag -> error("imported tags are not supported")
        }
    }

    private fun checkSupported(description: WasmFunction) {

        val freesAfterCall = description.parameters.any { parameter ->
            parameter.stringAllocationStrategy?.freeAfterCall == true
        }

        check(description.returnType.type != Scalar.String) { "an import cannot return a string" }
        check(!freesAfterCall) { "freeAfterCall does not apply to an import, whose strings belong to the module" }
    }

    private fun groups(
        functions: List<ImportFunction>,
        interfaceName: String,
    ): List<ImportGroup> {

        val names = NameAllocator(preallocateKeywords = false)
        val taken = mutableSetOf(IMPORTS_INTERFACE_NAME, interfaceName)

        return functions.groupBy(ImportFunction::moduleName).map { (moduleName, imports) ->

            val formatted = classNameFormatter(moduleName)
            val available = if (formatted.isEmpty() || formatted in taken) {
                formatted + "Module"
            } else {
                formatted
            }
            val name = names.newName(available)
            taken.add(name)

            ImportGroup(moduleName, name, imports)
        }
    }

    private fun prefixSharedNames(groups: List<ImportGroup>): List<ImportGroup> {

        val sharedNames = groups
            .flatMap { group -> group.functions.map { import -> import.function.name }.distinct() }
            .groupingBy { name -> name }
            .eachCount()
            .filterValues { count -> count > 1 }
            .keys

        return groups.map { group ->

            val prefix = group.interfaceName.replaceFirstChar(Char::lowercaseChar)
            val functions = group.functions.map { import ->

                val name = import.function.name
                if (name in sharedNames) {
                    import.copy(function = import.function.copy(name = prefix + name.replaceFirstChar(Char::uppercaseChar)))
                } else {
                    import
                }
            }

            group.copy(functions = functions)
        }
    }

    private fun distinctSignatures(
        groups: List<ImportGroup>,
        logger: BindgenLogger,
    ): List<ImportGroup> {

        val signatures = mutableSetOf<FunctionSignature>()

        return groups.mapNotNull { group ->

            val functions = group.functions.filter { import ->

                val function = import.function
                val distinct = signatures.add(function.signature)
                if (!distinct) {
                    logger.error(
                        "Failed to generate import ${import.moduleName}.${function.wasmName} because " +
                            "another import is already called ${function.name} with the same parameters",
                    )
                }

                distinct
            }

            if (functions.isEmpty()) {
                null
            } else {
                group.copy(functions = functions)
            }
        }
    }
}
