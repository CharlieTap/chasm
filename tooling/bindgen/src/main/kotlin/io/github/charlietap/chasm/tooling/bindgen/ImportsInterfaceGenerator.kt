package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.ExperimentalKotlinPoetApi
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.NameAllocator
import com.squareup.kotlinpoet.TypeSpec

internal class ImportsInterfaceGenerator(
    private val functionGenerator: FunctionGenerator = FunctionGenerator(),
) {
    operator fun invoke(
        packageName: String,
        interfaceName: String,
        groups: List<ImportGroup>,
    ): List<TypeSpec> {

        val interfaceClassName = ClassName(packageName, interfaceName)

        return when (groups.size) {
            0 -> emptyList()
            1 -> listOf(groupInterface(IMPORTS_INTERFACE_NAME, interfaceClassName, groups.single()))
            else -> {
                val imports = TypeSpec.interfaceBuilder(IMPORTS_INTERFACE_NAME)
                    .addSuperinterfaces(groups.map { group -> interfaceClassName.nestedClass(group.interfaceName) })
                    .build()

                listOf(imports) + groups.map { group -> groupInterface(group.interfaceName, interfaceClassName, group) }
            }
        }
    }

    private fun groupInterface(
        name: String,
        interfaceClassName: ClassName,
        group: ImportGroup,
    ): TypeSpec {
        return TypeSpec.interfaceBuilder(name)
            .addFunctions(group.functions.map { import -> importFunction(interfaceClassName, import.function) })
            .build()
    }

    @OptIn(ExperimentalKotlinPoetApi::class)
    private fun importFunction(
        interfaceClassName: ClassName,
        function: Function,
    ): FunSpec {

        val names = NameAllocator(preallocateKeywords = false)
        function.params.forEach { param -> names.newName(param.name) }

        return functionGenerator(interfaceClassName.packageName, function)
            .toBuilder()
            .contextParameter(names.newName(INSTANCE_NAME), interfaceClassName)
            .build()
    }
}
