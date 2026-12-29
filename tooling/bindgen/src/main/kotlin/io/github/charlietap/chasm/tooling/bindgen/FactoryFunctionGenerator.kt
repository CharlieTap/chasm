package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.BYTE_ARRAY
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.ParameterSpec

internal class FactoryFunctionGenerator(
    private val importFunctionGenerator: ImportFunctionGenerator = ImportFunctionGenerator(),
) {
    operator fun invoke(
        wasmInterface: WasmInterface,
        visibility: InterfaceVisibility,
        stacktraces: Boolean,
        names: ImplementationNames,
    ): FunSpec {

        val interfaceClassName = ClassName(wasmInterface.packageName, wasmInterface.interfaceName)
        val hasImports = wasmInterface.imports.isNotEmpty()
        val functions = if (hasImports) "functions" else "emptyList()"
        val wasiConfig = if (wasmInterface.linksWasiPreview1) WASI_CONFIG_PARAMETER_NAME else "null"

        return FunSpec.builder(wasmInterface.interfaceName.replaceFirstChar(Char::lowercaseChar)).apply {

            addModifiers(visibility.modifier, KModifier.SUSPEND)
            addParameter(BINARY_PARAMETER_NAME, BYTE_ARRAY)
            if (hasImports) {
                addParameter(IMPORTS_PARAMETER_NAME, interfaceClassName.nestedClass(IMPORTS_INTERFACE_NAME))
            }
            if (wasmInterface.linksWasiPreview1) {
                addParameter(
                    ParameterSpec.builder(WASI_CONFIG_PARAMETER_NAME, WASI_CONFIG_CLASS_NAME)
                        .defaultValue("%T()", WASI_CONFIG_CLASS_NAME)
                        .build(),
                )
            }
            returns(interfaceClassName)

            if (hasImports) {
                addStatement("lateinit var %L: %L", INSTANCE_NAME, wasmInterface.implementationName)
                addCode(importFunctions(wasmInterface, names))
            }
            addCode(
                "return %M(binary, %L, %L, stacktraces = %L) { %L ->",
                INSTANTIATE_FUNCTION,
                functions,
                wasiConfig,
                stacktraces,
                MODULE_INSTANCE_NAME,
            )
            addCode(creation(wasmInterface, hasImports))
            addCode("}\n")
        }.build()
    }

    private fun importFunctions(
        wasmInterface: WasmInterface,
        names: ImplementationNames,
    ): CodeBlock {

        val imports = CodeBlock.builder().add("val functions = listOf(\n").indent()

        wasmInterface.imports.flatMap(ImportGroup::functions).forEach { import ->
            imports.add("%L,\n", importFunctionGenerator(import, names.stringMemory))
        }

        return imports.unindent().add(")\n").build()
    }

    private fun creation(
        wasmInterface: WasmInterface,
        hasImports: Boolean,
    ): CodeBlock {

        val implementation = CodeBlock.of("%L(%L)", wasmInterface.implementationName, MODULE_INSTANCE_NAME)

        if (!hasImports && wasmInterface.initializers.isEmpty()) {
            return CodeBlock.of(" %L ", implementation)
        }

        return CodeBlock.builder().apply {
            add("\n")
            indent()
            addStatement(if (hasImports) "%L = %L" else "val %L = %L", INSTANCE_NAME, implementation)
            wasmInterface.initializers.forEach { initializer ->
                addStatement("%L.function(%S).invoke()", MODULE_INSTANCE_NAME, initializer)
            }
            addStatement("%L", INSTANCE_NAME)
            unindent()
        }.build()
    }
}
