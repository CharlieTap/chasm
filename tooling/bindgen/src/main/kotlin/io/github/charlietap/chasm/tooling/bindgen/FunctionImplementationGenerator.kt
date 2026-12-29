package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.NameAllocator
import io.github.charlietap.chasm.tooling.bindgen.ext.asTypeName
import io.github.charlietap.chasm.tooling.bindgen.ext.readFrom
import io.github.charlietap.chasm.tooling.bindgen.ext.writeTo

internal class FunctionImplementationGenerator(
    private val stringArgumentGenerator: StringArgumentGenerator = StringArgumentGenerator(),
    private val stringResultGenerator: StringResultGenerator = StringResultGenerator(),
) {
    operator fun invoke(
        packageName: String,
        function: Function,
        names: ImplementationNames,
    ): FunSpec {

        val scope = FunctionScope(function, names)
        val strings = function.params
            .filter { param -> param.type == Scalar.String }
            .map(scope::stringArgument)

        return FunSpec.builder(function.name).apply {
            addModifiers(KModifier.OVERRIDE)
            returns(function.returns.type.asTypeName(packageName))
            function.params.forEach { param -> addParameter(param.name, param.type.asTypeName(packageName)) }
            writeBody(packageName, function, scope, strings, returnKeyword = "return ")
        }.build()
    }

    private fun FunSpec.Builder.writeBody(
        packageName: String,
        function: Function,
        scope: FunctionScope,
        strings: List<StringArgument>,
        returnKeyword: String,
    ) {

        val string = strings.firstOrNull()
        if (string == null) {
            writeCall(packageName, function, scope, returnKeyword)
            return
        }

        val remaining = strings.drop(1)
        val size = stringArgumentGenerator.size(string)
        val prefix = if (function.returns.type == Scalar.Unit) "" else returnKeyword

        addStatement("val %N = %N.encodeToByteArray()", string.bytes, string.param.name)
        if (string.param.stringAllocationStrategy?.freeAfterCall == true) {
            beginControlFlow("%L%L.withAllocation(%L) { %N ->", prefix, scope.allocator, size, string.allocation)
            addCode(stringArgumentGenerator.write(string, scope.memory))
            writeBody(packageName, function, scope, remaining, returnKeyword = "")
            endControlFlow()
        } else {
            addStatement("val %N = %L.alloc(%L)", string.allocation, scope.allocator, size)
            addCode(stringArgumentGenerator.write(string, scope.memory))
            writeBody(packageName, function, scope, remaining, returnKeyword)
        }
    }

    private fun FunSpec.Builder.writeCall(
        packageName: String,
        function: Function,
        scope: FunctionScope,
        returnKeyword: String,
    ) {
        writeArguments(function, scope)
        addStatement("%L.invoke()", scope.call)

        when (val type = function.returns.type) {
            Scalar.Unit -> Unit
            Scalar.String -> addCode(stringResultGenerator(function, scope, returnKeyword))
            is Aggregate -> addCode(aggregateResult(packageName, type, scope, returnKeyword))
            else -> addStatement("%L%L", returnKeyword, type.readFrom(scope.call, 0))
        }
    }

    private fun FunSpec.Builder.writeArguments(
        function: Function,
        scope: FunctionScope,
    ) {
        val arguments = function.params.flatMap { param ->
            if (param.type == Scalar.String) {
                stringArgumentGenerator.arguments(scope.stringArgument(param))
            } else {
                listOf(param.type to CodeBlock.of("%N", param.name))
            }
        }
        arguments.forEachIndexed { index, (type, value) ->
            addStatement("%L", type.writeTo(scope.call, index, value))
        }
    }

    private fun aggregateResult(
        packageName: String,
        type: Aggregate,
        scope: FunctionScope,
        returnKeyword: String,
    ): CodeBlock {
        return CodeBlock.builder()
            .add("%L%T(\n", returnKeyword, type.asTypeName(packageName))
            .indent()
            .apply {
                type.generated.fields.forEachIndexed { index, field ->
                    add("%N = %L,\n", field.name, field.type.readFrom(scope.call, index))
                }
            }
            .unindent()
            .add(")\n")
            .build()
    }
}

internal class FunctionScope(
    private val function: Function,
    private val names: ImplementationNames,
) {

    private val locals = names.locals(function)

    private val strings = function.params
        .filter { param -> param.type == Scalar.String }
        .associateWith { param -> locals.stringArgument(param) }

    val allocator = member(names.allocator)

    val call = member(names.call(function))

    val memory: CodeBlock
        get() {
            return member(requireNotNull(names.stringMemory))
        }

    fun local(name: String): String {
        return locals.newName(name)
    }

    fun stringArgument(param: FunctionParameter): StringArgument {
        return strings.getValue(param)
    }

    private fun member(name: String): CodeBlock {

        val shadowed = function.params.any { param -> param.name == name }

        return if (shadowed) {
            CodeBlock.of("this.%N", name)
        } else {
            CodeBlock.of("%N", name)
        }
    }

    private fun NameAllocator.stringArgument(param: FunctionParameter): StringArgument {
        return StringArgument(
            param = param,
            bytes = newName(param.name + "Bytes"),
            allocation = newName(param.name + "Alloc"),
        )
    }
}

internal data class StringArgument(
    val param: FunctionParameter,
    val bytes: String,
    val allocation: String,
)
