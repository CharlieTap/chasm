package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.NameAllocator
import com.squareup.kotlinpoet.joinToCode
import io.github.charlietap.chasm.tooling.bindgen.ext.readFrom
import io.github.charlietap.chasm.tooling.bindgen.ext.writeTo

internal class ImportFunctionGenerator(
    private val stringReadGenerator: StringReadGenerator = StringReadGenerator(),
) {
    operator fun invoke(
        import: ImportFunction,
        stringMemory: String?,
    ): CodeBlock {

        val function = import.function
        val usesCall = function.params.isNotEmpty() || function.returns.type != Scalar.Unit
        val callName = if (usesCall) CALL_NAME else "_"

        return CodeBlock.builder()
            .add("%T(%S, %S) { %L ->\n", FUNCTION_IMPORT_CLASS_NAME, import.moduleName, function.wasmName, callName)
            .indent()
            .add(body(function, stringMemory))
            .unindent()
            .add("}")
            .build()
    }

    private fun body(
        function: Function,
        stringMemory: String?,
    ): CodeBlock {

        val names = NameAllocator(preallocateKeywords = false).apply {
            FACTORY_NAMES.forEach { name -> newName(name) }
        }
        val statements = CodeBlock.builder()
        val arguments = mutableListOf<CodeBlock>()
        var index = 0

        function.params.forEach { param ->
            if (param.type == Scalar.String) {
                val encoding = requireNotNull(param.stringEncodingStrategy)
                val memory = CodeBlock.of("%L.%N", INSTANCE_NAME, requireNotNull(stringMemory))
                val read = stringReadGenerator(encoding, CALL, index, memory) { name ->
                    names.newName(param.name + name.replaceFirstChar(Char::uppercaseChar))
                }
                val argument = names.newName(param.name)
                statements.add(read.statements)
                statements.addStatement("val %N = %L", argument, read.string)
                arguments.add(CodeBlock.of("%N", argument))
                index += encoding.valueCount
            } else {
                arguments.add(param.type.readFrom(CALL, index))
                index++
            }
        }

        val call = CodeBlock.of(
            "context(%L) { imports.%N(%L) }",
            INSTANCE_NAME,
            function.name,
            arguments.joinToCode(),
        )

        return statements.add(result(function, call, names)).build()
    }

    private fun result(
        function: Function,
        call: CodeBlock,
        names: NameAllocator,
    ): CodeBlock {

        val statements = CodeBlock.builder()

        when (val type = function.returns.type) {
            Scalar.Unit -> statements.addStatement("%L", call)
            is Aggregate -> {
                val result = names.newName("result")
                statements.addStatement("val %N = %L", result, call)
                type.generated.fields.forEachIndexed { index, field ->
                    statements.addStatement("%L", field.type.writeTo(CALL, index, CodeBlock.of("%N.%N", result, field.name)))
                }
            }
            else -> statements.addStatement("%L", type.writeTo(CALL, 0, call))
        }

        return statements.build()
    }
}

private const val CALL_NAME = "call"

private val CALL = CodeBlock.of(CALL_NAME)

private val FACTORY_NAMES = listOf(CALL_NAME, INSTANCE_NAME, IMPORTS_PARAMETER_NAME, BINARY_PARAMETER_NAME, WASI_CONFIG_PARAMETER_NAME)
