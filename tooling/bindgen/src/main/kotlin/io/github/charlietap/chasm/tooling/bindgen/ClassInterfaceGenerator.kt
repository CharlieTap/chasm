package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.INT
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import io.github.charlietap.chasm.tooling.bindgen.ext.asTypeName

internal class FunctionGenerator {
    operator fun invoke(
        packageName: String,
        function: Function,
    ): FunSpec {
        return FunSpec.builder(function.name)
            .addModifiers(KModifier.ABSTRACT)
            .apply {
                function.params.forEach { param -> addParameter(param.name, param.type.asTypeName(packageName)) }
            }
            .returns(function.returns.type.asTypeName(packageName))
            .build()
    }
}

internal class ClassInterfaceGenerator(
    private val functionGenerator: FunctionGenerator = FunctionGenerator(),
    private val importsInterfaceGenerator: ImportsInterfaceGenerator = ImportsInterfaceGenerator(),
) {
    operator fun invoke(
        wasmInterface: WasmInterface,
        visibility: InterfaceVisibility,
    ): TypeSpec {

        val packageName = wasmInterface.packageName
        val interfaceName = wasmInterface.interfaceName

        return TypeSpec.interfaceBuilder(interfaceName).apply {

            addModifiers(visibility.modifier)

            wasmInterface.functions.forEach { function ->
                addFunction(functionGenerator(packageName, function))
            }
            wasmInterface.properties.forEach { property ->
                addProperty(
                    PropertySpec.builder(property.name, property.type.asTypeName(packageName))
                        .mutable(!property.const)
                        .build(),
                )
            }
            wasmInterface.memories.filter(MemoryBinding::exposed).forEach { memory ->
                addProperty(memory.name, MEMORY_CLASS_NAME)
            }
            if (wasmInterface.exposesExitCode) {
                addProperty(EXIT_CODE_PROPERTY_NAME, INT.copy(nullable = true))
            }
            addTypes(importsInterfaceGenerator(packageName, interfaceName, wasmInterface.imports))
        }.build()
    }
}
