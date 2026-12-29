package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import io.github.charlietap.chasm.tooling.bindgen.ext.asTypeName

internal class DataClassGenerator {
    operator fun invoke(
        packageName: String,
        visibility: InterfaceVisibility,
        type: GeneratedType,
    ): TypeSpec {

        val constructor = FunSpec.constructorBuilder()
        val dataClass = TypeSpec.classBuilder(ClassName(packageName, type.name))
            .addModifiers(visibility.modifier, KModifier.DATA)

        type.fields.forEach { field ->
            val typeName = field.type.asTypeName(packageName)
            constructor.addParameter(field.name, typeName)
            dataClass.addProperty(PropertySpec.builder(field.name, typeName).initializer("%N", field.name).build())
        }

        return dataClass.primaryConstructor(constructor.build()).build()
    }
}

internal class WasmInterfaceGenerator(
    private val dataClassGenerator: DataClassGenerator = DataClassGenerator(),
    private val classInterfaceGenerator: ClassInterfaceGenerator = ClassInterfaceGenerator(),
    private val factoryFunctionGenerator: FactoryFunctionGenerator = FactoryFunctionGenerator(),
    private val classImplementationGenerator: ClassImplementationGenerator = ClassImplementationGenerator(),
) {
    operator fun invoke(
        wasmInterface: WasmInterface,
        visibility: InterfaceVisibility,
        stacktraces: Boolean,
    ): List<FileSpec> {
        return listOf(
            interfaceFile(wasmInterface, visibility),
            implementationFile(wasmInterface, visibility, stacktraces),
        )
    }

    private fun interfaceFile(
        wasmInterface: WasmInterface,
        visibility: InterfaceVisibility,
    ): FileSpec {
        return FileSpec.builder(wasmInterface.packageName, wasmInterface.interfaceName)
            .addTypes(wasmInterface.types.map { type -> dataClassGenerator(wasmInterface.packageName, visibility, type) })
            .addType(classInterfaceGenerator(wasmInterface, visibility))
            .build()
    }

    private fun implementationFile(
        wasmInterface: WasmInterface,
        visibility: InterfaceVisibility,
        stacktraces: Boolean,
    ): FileSpec {

        val names = ImplementationNames(wasmInterface)

        return FileSpec.builder(wasmInterface.packageName, wasmInterface.implementationName)
            .addAnnotation(
                AnnotationSpec.builder(ClassName("kotlin", "OptIn"))
                    .useSiteTarget(AnnotationSpec.UseSiteTarget.FILE)
                    .addMember("%T::class", INTERNAL_CHASM_API_CLASS_NAME)
                    .build(),
            )
            .addFunction(factoryFunctionGenerator(wasmInterface, visibility, stacktraces, names))
            .addType(classImplementationGenerator(wasmInterface, names))
            .build()
    }
}
