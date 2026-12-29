package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.type.ValueType

internal data class Aggregate(
    val generated: GeneratedType,
) : Type

internal data class AnyReferenceType(
    val nullable: Boolean,
) : Type

internal data class FunctionParameter(
    val name: String,
    val type: Type,
    val stringAllocationStrategy: StringAllocationStrategy? = null,
    val stringEncodingStrategy: StringEncodingStrategy? = null,
)

internal data class FunctionReturn(
    val type: Type,
    val stringEncodingStrategy: StringEncodingStrategy? = null,
)

internal data class Function(
    val name: String,
    val params: List<FunctionParameter>,
    val returns: FunctionReturn,
    val resultTypes: List<ValueType>,
    val wasmName: String,
)

internal data class FunctionSignature(
    val name: String,
    val paramTypes: List<Type>,
)

internal val Function.signature: FunctionSignature
    get() {

        val paramTypes = params.map { param ->
            if (param.type is AnyReferenceType) {
                AnyReferenceType(nullable = true)
            } else {
                param.type
            }
        }

        return FunctionSignature(name, paramTypes)
    }

internal val Function.usesStrings: Boolean
    get() {
        return returns.type == Scalar.String || params.any { param -> param.type == Scalar.String }
    }

internal data class Field(
    val name: String,
    val type: Type,
)

internal data class GeneratedType(
    val name: String,
    val fields: List<Field>,
)

internal data class Property(
    val name: String,
    val type: Type,
    val const: Boolean,
    val wasmName: String,
)

internal data class MemoryBinding(
    val name: String,
    val wasmName: String,
    val exposed: Boolean,
)

internal data class ImportFunction(
    val moduleName: String,
    val function: Function,
)

internal data class ImportGroup(
    val moduleName: String,
    val interfaceName: String,
    val functions: List<ImportFunction>,
)

internal data class WasmInterface(
    val interfaceName: String,
    val packageName: String,
    val allocator: ExportedAllocator?,
    val initializers: Set<String>,
    val types: List<GeneratedType>,
    val functions: List<Function>,
    val properties: List<Property>,
    val memories: List<MemoryBinding> = emptyList(),
    val imports: List<ImportGroup> = emptyList(),
    val linksWasiPreview1: Boolean = false,
    val exposesExitCode: Boolean = false,
)

internal val WasmInterface.implementationName: String
    get() {
        return interfaceName + "Impl"
    }

internal val WasmInterface.importsUseStrings: Boolean
    get() {
        return imports.any { group -> group.functions.any { import -> import.function.usesStrings } }
    }
