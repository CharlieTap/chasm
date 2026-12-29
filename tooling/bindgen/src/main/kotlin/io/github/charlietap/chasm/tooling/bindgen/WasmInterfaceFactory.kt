package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.NameAllocator
import io.github.charlietap.chasm.embedding.shapes.ExportDefinition
import io.github.charlietap.chasm.embedding.shapes.FunctionNameData
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.tooling.bindgen.ext.asType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ValueType

internal class WasmFunctionValidator {
    operator fun invoke(
        function: WasmFunction,
        type: FunctionType,
    ) {

        val expectedParams = function.parameters.flatMap { parameter ->
            convertToNumberTypes(parameter.type, parameter.stringEncodingStrategy)
        }

        if (!matches(expectedParams, type.params.types)) {
            throw IllegalStateException(
                "Function definition defines parameters $expectedParams but actual wasm function expects ${type.params.types}",
            )
        }

        val expectedReturns = function.returnType.let { returnType ->
            convertToNumberTypes(returnType.type, returnType.stringEncodingStrategy)
        }

        if (!matches(expectedReturns, type.results.types)) {
            throw IllegalStateException(
                "Function definition defines return type $expectedReturns but actual wasm function returns ${type.results.types}",
            )
        }
    }

    private fun matches(
        expected: List<ExpectedValueType>,
        actual: List<ValueType>,
    ): Boolean {
        return expected.size == actual.size && expected.zip(actual).all { (expectedType, actualType) ->
            expectedType.matches(actualType)
        }
    }

    private fun convertToNumberTypes(
        input: Type,
        encodingStrategy: StringEncodingStrategy?,
    ): List<ExpectedValueType> {
        return when (input) {
            is Aggregate -> {
                input.generated.fields.flatMap { field ->
                    convertToNumberTypes(field.type, null)
                }
            }
            Scalar.Integer -> listOf(ExactValueType(ValueType.Number(NumberType.I32)))
            Scalar.Long -> listOf(ExactValueType(ValueType.Number(NumberType.I64)))
            Scalar.Float -> listOf(ExactValueType(ValueType.Number(NumberType.F32)))
            Scalar.Double -> listOf(ExactValueType(ValueType.Number(NumberType.F64)))
            Scalar.String -> {
                when (requireNotNull(encodingStrategy)) {
                    StringEncodingStrategy.POINTER_AND_LENGTH -> listOf(
                        ExactValueType(ValueType.Number(NumberType.I32)),
                        ExactValueType(ValueType.Number(NumberType.I32)),
                    )
                    StringEncodingStrategy.NULL_TERMINATED -> listOf(ExactValueType(ValueType.Number(NumberType.I32)))
                    StringEncodingStrategy.LENGTH_PREFIXED -> listOf(ExactValueType(ValueType.Number(NumberType.I32)))
                    StringEncodingStrategy.PACKED_POINTER_AND_LENGTH -> listOf(ExactValueType(ValueType.Number(NumberType.I64)))
                }
            }
            Scalar.Unit -> emptyList()
            Reference -> listOf(ReferenceValueType)
            else -> throw IllegalArgumentException("Unknown type: $input")
        }
    }
}

internal sealed interface ExpectedValueType {
    fun matches(actual: ValueType): Boolean
}

internal data class ExactValueType(
    val type: ValueType,
) : ExpectedValueType {

    override fun matches(actual: ValueType): Boolean {
        return actual == type
    }

    override fun toString(): String {
        return type.toString()
    }
}

internal data object ReferenceValueType : ExpectedValueType {

    override fun matches(actual: ValueType): Boolean {
        return actual is ValueType.Reference
    }

    override fun toString(): String {
        return "a reference"
    }
}

internal class CamelCaseFormatter {
    operator fun invoke(snakeCase: String): String {
        return snakeCase.replace(CHARACTERS_KOTLIN_REFUSES, "_").removePrefix("_").split('_')
            .mapIndexed { index, word ->
                if (index == 0) word else word.replaceFirstChar { it.uppercaseChar() }
            }.joinToString("")
    }

    private companion object {
        val CHARACTERS_KOTLIN_REFUSES = Regex("[.;/<>:`\\[\\]\\\\]")
    }
}

internal class ClassNameFormatter(
    private val camelCaseFormatter: CamelCaseFormatter = CamelCaseFormatter(),
) {
    operator fun invoke(snakeCase: String): String {
        return camelCaseFormatter(snakeCase).let { name ->
            name.replaceFirstChar { it.uppercaseChar() }
        }
    }
}

internal class AllocatorValidator() {
    operator fun invoke(
        allocator: ExportedAllocator?,
        functions: List<Function>,
        info: ModuleInfo,
    ) {
        if (allocator == null) {
            val functionsWithStringParams = functions.filter { function ->
                function.params.any { param -> param.type == Scalar.String }
            }
            if (functionsWithStringParams.isNotEmpty()) {
                val names = functionsWithStringParams.joinToString { it.name }
                throw IllegalStateException(
                    "String parameter(s) specified for function(s) $names but no allocator configured. " +
                        "Configure an allocator in the module extension.",
                )
            }
        } else {
            val allocName = allocator.allocationFunction
            val freeName = allocator.deallocationFunction

            val allocExport = info.exports.firstOrNull { it.name == allocName }
                ?: throw IllegalStateException("Allocator function '$allocName' not found in module exports")
            val freeExport = info.exports.firstOrNull { it.name == freeName }
                ?: throw IllegalStateException("Deallocator function '$freeName' not found in module exports")

            val i32 = ValueType.Number(NumberType.I32)

            val allocType = (allocExport.type as? ExternalType.Function)?.functionType
                ?: throw IllegalStateException("Export '$allocName' is not a function")
            val freeType = (freeExport.type as? ExternalType.Function)?.functionType
                ?: throw IllegalStateException("Export '$freeName' is not a function")

            if (allocType.params.types != listOf(i32) || allocType.results.types != listOf(i32)) {
                throw IllegalStateException(
                    "Allocator '$allocName' has wrong signature. Expected (i32) -> i32, " +
                        "found params=${allocType.params.types}, results=${allocType.results.types}",
                )
            }
            if (freeType.params.types != listOf(i32) || freeType.results.types.isNotEmpty()) {
                throw IllegalStateException(
                    "Deallocator '$freeName' has wrong signature. Expected (i32) -> Unit, " +
                        "found params=${freeType.params.types}, results=${freeType.results.types}",
                )
            }
        }
    }
}

internal class ParameterFactory {
    operator fun invoke(
        params: List<ValueType>,
        localNames: List<String>?,
    ): List<FunctionParameter> {

        val names = localNames.orEmpty().take(params.size)
        val repeatedNames = names.groupingBy { name -> name }.eachCount().filterValues { count -> count > 1 }.keys

        return params.mapIndexed { index, param ->
            FunctionParameter(
                name = names.getOrNull(index)?.takeIf { name -> name !in repeatedNames } ?: "p$index",
                type = param.asType(),
            )
        }
    }
}

internal class ReturnTypeFactory(
    private val classNameFormatter: ClassNameFormatter = ClassNameFormatter(),
) {
    operator fun invoke(
        name: String,
        input: List<ValueType>,
        types: MutableMap<String, GeneratedType>,
    ): Type {
        return when (input.size) {
            0 -> Scalar.Unit
            1 -> input.single().asType()
            else -> aggregate(classNameFormatter(name) + "Result", input, types)
        }
    }

    private fun aggregate(
        name: String,
        input: List<ValueType>,
        types: MutableMap<String, GeneratedType>,
    ): Aggregate {

        val fields = input.mapIndexed { index, type -> Field("r$index", type.asType()) }
        val type = GeneratedType(name, fields)
        val existing = types.getOrPut(name) { type }

        check(existing == type) { "$name already holds the results of another function" }

        return Aggregate(type)
    }
}

internal class FunctionFactory(
    private val formatter: CamelCaseFormatter = CamelCaseFormatter(),
    private val functionValidator: WasmFunctionValidator = WasmFunctionValidator(),
    private val parameterFactory: ParameterFactory = ParameterFactory(),
    private val returnTypeFactory: ReturnTypeFactory = ReturnTypeFactory(),
) {
    operator fun invoke(
        name: String,
        type: FunctionType,
        types: MutableMap<String, GeneratedType>,
        function: WasmFunction?,
        nameData: FunctionNameData?,
    ): Function {

        val kotlinName = formatter(name)
        check(kotlinName.isNotEmpty()) { "its name has no characters Kotlin can use" }

        if (function != null) {
            functionValidator(function, type)
        }

        val params = if (function == null) {
            parameterFactory(type.params.types, nameData?.localNames)
        } else {
            definedParameters(function, type)
        }
        val returns = if (function == null) {
            FunctionReturn(returnTypeFactory(name, type.results.types, types))
        } else {
            definedReturn(function.returnType, type)
        }

        return Function(
            name = kotlinName,
            params = params,
            returns = returns,
            resultTypes = type.results.types,
            wasmName = name,
        )
    }

    private fun definedParameters(
        function: WasmFunction,
        type: FunctionType,
    ): List<FunctionParameter> {

        var wasmParameterIndex = 0

        return function.parameters.map { parameter ->

            val wasmParameter = type.params.types[wasmParameterIndex]
            wasmParameterIndex += parameter.stringEncodingStrategy?.valueCount ?: 1

            FunctionParameter(
                name = parameter.name,
                type = if (parameter.type == Reference) wasmParameter.asType() else parameter.type,
                stringAllocationStrategy = parameter.stringAllocationStrategy,
                stringEncodingStrategy = parameter.stringEncodingStrategy,
            )
        }
    }

    private fun definedReturn(
        definition: ReturnTypeDefinition,
        type: FunctionType,
    ): FunctionReturn {
        return FunctionReturn(
            type = if (definition.type == Reference) type.results.types.single().asType() else definition.type,
            stringEncodingStrategy = definition.stringEncodingStrategy,
        )
    }
}

internal class GlobalPropertyFactory(
    private val formatter: CamelCaseFormatter = CamelCaseFormatter(),
) {
    operator fun invoke(
        name: String,
        type: GlobalType,
    ): Property {

        val valueType = type.valueType
        check(valueType is ValueType.Number) { "a global of type $valueType is not supported" }

        val kotlinName = formatter(name)
        check(kotlinName.isNotEmpty()) { "its name has no characters Kotlin can use" }

        return Property(
            name = kotlinName,
            type = valueType.asType(),
            const = type.mutability == Mutability.Const,
            wasmName = name,
        )
    }
}

internal data class MemoryExport(
    val name: String,
    val exposed: Boolean,
)

internal class MemoryBindingFactory {
    operator fun invoke(
        exports: List<MemoryExport>,
        reservedNames: Set<String>,
    ): List<MemoryBinding> {

        val names = NameAllocator()
        reservedNames.forEach { name -> names.newName(name) }

        return exports.map { export ->
            MemoryBinding(
                name = names.newName(if (export.exposed) export.name else "_" + export.name),
                wasmName = export.name,
                exposed = export.exposed,
            )
        }
    }
}

internal class ExportExcluder() {
    operator fun invoke(
        name: String,
        allocator: ExportedAllocator?,
        ignoredExports: Set<String>,
    ): Boolean {

        val allocatorFunctions = allocator?.let {
            setOf(it.allocationFunction, it.deallocationFunction)
        } ?: emptySet()
        val ignored = ignoredExports + allocatorFunctions

        return ignored.contains(name)
    }
}

internal class WasmInterfaceFactory(
    private val functionFactory: FunctionFactory = FunctionFactory(),
    private val globalPropertyFactory: GlobalPropertyFactory = GlobalPropertyFactory(),
    private val memoryBindingFactory: MemoryBindingFactory = MemoryBindingFactory(),
    private val importGroupFactory: ImportGroupFactory = ImportGroupFactory(),
    private val allocatorValidator: AllocatorValidator = AllocatorValidator(),
    private val exportExcluder: ExportExcluder = ExportExcluder(),
) {
    operator fun invoke(
        info: ModuleInfo,
        options: BindingOptions,
        logger: BindgenLogger,
    ): WasmInterface {

        val wasi = options.wasi
        val linksWasiPreview1 = wasi is WasiLinking.Automatic &&
            info.imports.any { definition -> definition.moduleName == WASI_PREVIEW1_MODULE_NAME }
        val exposesExitCode = linksWasiPreview1 && wasi.generateExitCode
        val runsReactorInitializer = linksWasiPreview1 && wasi.initialize && info.exports.any(::isReactorInitializer)
        val initializers = if (runsReactorInitializer) {
            setOf(REACTOR_INITIALIZER_EXPORT_NAME) + options.initializers
        } else {
            options.initializers
        }

        val functions = mutableListOf<Function>()
        val properties = mutableListOf<Property>()
        val memoryExports = mutableListOf<MemoryExport>()
        val types = mutableMapOf<String, GeneratedType>()
        val signatures = mutableSetOf<FunctionSignature>()
        val propertyNames = mutableSetOf<String>()
        val descriptions = options.functions.groupBy(WasmFunction::name)

        info.exports.forEach { export ->

            if (exportExcluder(export.name, options.allocator, options.ignoredExports)) {
                return@forEach
            }

            when (val type = export.type) {
                is ExternalType.Function -> {
                    try {
                        if (initializers.contains(export.name)) return@forEach
                        val function = functionFactory(
                            name = export.name,
                            type = type.functionType,
                            types = types,
                            function = descriptions[export.name]?.first(),
                            nameData = export.nameData as? FunctionNameData,
                        )
                        check(signatures.add(function.signature)) {
                            "another function is already called ${function.name} with the same parameters"
                        }
                        functions.add(function)
                    } catch (exception: Exception) {
                        logger.error("Failed to generate function ${export.name} because ${exception.message}")
                    }
                }
                is ExternalType.Global -> {
                    try {
                        if (options.generateTypesafeGlobalProperties) {
                            val property = globalPropertyFactory(export.name, type.globalType)
                            check(propertyNames.add(property.name)) { "another global is already called ${property.name}" }
                            properties.add(property)
                        }
                    } catch (exception: Exception) {
                        logger.error("Failed to generate global ${export.name} because ${exception.message}")
                    }
                }
                is ExternalType.Memory -> {
                    if (options.generateTypesafeMemoryProperties) {
                        memoryExports.add(MemoryExport(export.name, exposed = true))
                    }
                }
                is ExternalType.Table,
                is ExternalType.Tag,
                -> Unit
            }
        }

        val imports = importGroupFactory(info, options, types, logger)
        val importedFunctions = imports.flatMap(ImportGroup::functions).map(ImportFunction::function)
        val requiresMemory = (functions + importedFunctions).any(Function::usesStrings)
        if (requiresMemory && memoryExports.none { export -> export.name == DEFAULT_MEMORY_EXPORT_NAME }) {
            memoryExports.add(MemoryExport(DEFAULT_MEMORY_EXPORT_NAME, exposed = false))
        }

        val exitCodeName = if (exposesExitCode) setOf(EXIT_CODE_PROPERTY_NAME) else emptySet()
        val reservedNames = properties.map(Property::name).toSet() + exitCodeName
        val memories = memoryBindingFactory(memoryExports, reservedNames)

        allocatorValidator(options.allocator, functions, info)

        return WasmInterface(
            interfaceName = options.interfaceName,
            packageName = options.packageName,
            allocator = options.allocator,
            initializers = initializers,
            functions = functions,
            properties = properties,
            memories = memories,
            types = types.values.toList(),
            imports = imports,
            linksWasiPreview1 = linksWasiPreview1,
            exposesExitCode = exposesExitCode,
        )
    }

    private fun isReactorInitializer(export: ExportDefinition): Boolean {

        val functionType = (export.type as? ExternalType.Function)?.functionType

        return export.name == REACTOR_INITIALIZER_EXPORT_NAME &&
            functionType != null &&
            functionType.params.types.isEmpty() &&
            functionType.results.types.isEmpty()
    }

    private companion object {
        const val REACTOR_INITIALIZER_EXPORT_NAME = "_initialize"
    }
}
