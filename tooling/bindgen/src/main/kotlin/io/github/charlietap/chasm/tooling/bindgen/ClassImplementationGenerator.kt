package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.INT
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import io.github.charlietap.chasm.tooling.bindgen.ext.accessorSuffix
import io.github.charlietap.chasm.tooling.bindgen.ext.asTypeName

internal class ClassImplementationGenerator(
    private val functionImplementationGenerator: FunctionImplementationGenerator = FunctionImplementationGenerator(),
) {
    operator fun invoke(
        wasmInterface: WasmInterface,
        names: ImplementationNames,
    ): TypeSpec {

        val packageName = wasmInterface.packageName

        return TypeSpec.classBuilder(wasmInterface.implementationName).apply {
            addModifiers(KModifier.PRIVATE)
            addSuperinterface(ClassName(packageName, wasmInterface.interfaceName))
            addConstructor(wasmInterface, names)
            wasmInterface.functions.forEach { function -> addProperty(callProperty(function, names)) }
            wasmInterface.memories.forEach { memory -> addProperty(memoryProperty(memory, wasmInterface, names)) }
            wasmInterface.allocator?.let { allocator -> addProperty(allocatorProperty(allocator, names)) }
            wasmInterface.properties.forEach { property ->
                addProperty(globalProperty(property, names))
                addProperty(propertyImplementation(property, packageName, names))
            }
            if (wasmInterface.exposesExitCode) {
                addProperty(exitCodeProperty(names))
            }
            wasmInterface.functions.forEach { function ->
                addFunction(functionImplementationGenerator(packageName, function, names))
            }
        }.build()
    }

    private fun TypeSpec.Builder.addConstructor(
        wasmInterface: WasmInterface,
        names: ImplementationNames,
    ) {
        primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter(names.moduleInstance, MODULE_INSTANCE_CLASS_NAME)
                .build(),
        )
        if (wasmInterface.exposesExitCode) {
            addProperty(
                PropertySpec.builder(names.moduleInstance, MODULE_INSTANCE_CLASS_NAME)
                    .addModifiers(KModifier.PRIVATE)
                    .initializer("%N", names.moduleInstance)
                    .build(),
            )
        }
    }

    private fun callProperty(
        function: Function,
        names: ImplementationNames,
    ): PropertySpec {

        val resultCount = function.resultTypes.size
        val initializer = if (resultCount > 1) {
            CodeBlock.of("%N.function(%S, resultCount = %L)", names.moduleInstance, function.wasmName, resultCount)
        } else {
            CodeBlock.of("%N.function(%S)", names.moduleInstance, function.wasmName)
        }

        return PropertySpec.builder(names.call(function), UNBOXED_CALL_CLASS_NAME)
            .addModifiers(KModifier.PRIVATE)
            .initializer(initializer)
            .build()
    }

    private fun memoryProperty(
        memory: MemoryBinding,
        wasmInterface: WasmInterface,
        names: ImplementationNames,
    ): PropertySpec {

        val readByImports = wasmInterface.importsUseStrings && memory.name == names.stringMemory

        return PropertySpec.builder(memory.name, MEMORY_CLASS_NAME).apply {
            when {
                memory.exposed -> addModifiers(KModifier.OVERRIDE)
                !readByImports -> addModifiers(KModifier.PRIVATE)
            }
            initializer("%N.memory(%S)", names.moduleInstance, memory.wasmName)
        }.build()
    }

    private fun allocatorProperty(
        allocator: ExportedAllocator,
        names: ImplementationNames,
    ): PropertySpec {
        return PropertySpec.builder(names.allocator, WASM32_ALLOCATOR_CLASS_NAME)
            .addModifiers(KModifier.PRIVATE)
            .initializer(
                "%T(%N, %S, %S)",
                WASM32_ALLOCATOR_CLASS_NAME,
                names.moduleInstance,
                allocator.allocationFunction,
                allocator.deallocationFunction,
            )
            .build()
    }

    private fun globalProperty(
        property: Property,
        names: ImplementationNames,
    ): PropertySpec {
        return PropertySpec.builder(names.global(property), GLOBAL_CLASS_NAME)
            .addModifiers(KModifier.PRIVATE)
            .initializer("%N.global(%S)", names.moduleInstance, property.wasmName)
            .build()
    }

    private fun propertyImplementation(
        property: Property,
        packageName: String,
        names: ImplementationNames,
    ): PropertySpec {

        val global = names.global(property)
        val typeName = property.type.asTypeName(packageName)

        return PropertySpec.builder(property.name, typeName).apply {
            addModifiers(KModifier.OVERRIDE)
            mutable(!property.const)
            getter(
                FunSpec.getterBuilder()
                    .addStatement("return %N.read%L()", global, property.type.accessorSuffix)
                    .build(),
            )
            if (!property.const) {
                setter(
                    FunSpec.setterBuilder()
                        .addParameter("newValue", typeName)
                        .addStatement("%N.write%L(newValue)", global, property.type.accessorSuffix)
                        .build(),
                )
            }
        }.build()
    }

    private fun exitCodeProperty(names: ImplementationNames): PropertySpec {
        return PropertySpec.builder(EXIT_CODE_PROPERTY_NAME, INT.copy(nullable = true))
            .addModifiers(KModifier.OVERRIDE)
            .getter(
                FunSpec.getterBuilder()
                    .addStatement("return %N.exitCode", names.moduleInstance)
                    .build(),
            )
            .build()
    }
}
