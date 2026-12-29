package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.CodeBlock
import io.github.charlietap.chasm.tooling.bindgen.ext.readFrom

internal class StringArgumentGenerator {

    fun size(argument: StringArgument): CodeBlock {
        return when (argument.encoding) {
            StringEncodingStrategy.POINTER_AND_LENGTH,
            StringEncodingStrategy.PACKED_POINTER_AND_LENGTH,
            -> CodeBlock.of("%N.size", argument.bytes)
            StringEncodingStrategy.NULL_TERMINATED -> CodeBlock.of("%N.size + 1", argument.bytes)
            StringEncodingStrategy.LENGTH_PREFIXED -> CodeBlock.of("%N.size + 4", argument.bytes)
        }
    }

    fun write(
        argument: StringArgument,
        memory: CodeBlock,
    ): CodeBlock {

        val (_, bytes, allocation) = argument
        val code = CodeBlock.builder()

        when (argument.encoding) {
            StringEncodingStrategy.POINTER_AND_LENGTH,
            StringEncodingStrategy.PACKED_POINTER_AND_LENGTH,
            -> code.addStatement("%L.writeBytes(%N, %N)", memory, allocation, bytes)
            StringEncodingStrategy.NULL_TERMINATED -> {
                code.addStatement("%L.writeBytes(%N, %N)", memory, allocation, bytes)
                code.addStatement("%L.writeByte(%N + %N.size, 0)", memory, allocation, bytes)
            }
            StringEncodingStrategy.LENGTH_PREFIXED -> {
                code.addStatement("%L.writeInt(%N, %N.size)", memory, allocation, bytes)
                code.addStatement("%L.writeBytes(%N + 4, %N)", memory, allocation, bytes)
            }
        }

        return code.build()
    }

    fun arguments(argument: StringArgument): List<Pair<Type, CodeBlock>> {

        val (_, bytes, allocation) = argument

        return when (argument.encoding) {
            StringEncodingStrategy.POINTER_AND_LENGTH -> listOf(
                Scalar.Integer to CodeBlock.of("%N", allocation),
                Scalar.Integer to CodeBlock.of("%N.size", bytes),
            )
            StringEncodingStrategy.NULL_TERMINATED,
            StringEncodingStrategy.LENGTH_PREFIXED,
            -> listOf(Scalar.Integer to CodeBlock.of("%N", allocation))
            StringEncodingStrategy.PACKED_POINTER_AND_LENGTH -> listOf(
                Scalar.Long to CodeBlock.of("(%N.toLong() shl 32) or (%N.size.toLong() and 0xFFFFFFFFL)", allocation, bytes),
            )
        }
    }

    private val StringArgument.encoding: StringEncodingStrategy
        get() {
            return requireNotNull(param.stringEncodingStrategy)
        }
}

internal class StringResultGenerator(
    private val stringReadGenerator: StringReadGenerator = StringReadGenerator(),
) {
    operator fun invoke(
        function: Function,
        scope: FunctionScope,
        returnKeyword: String,
    ): CodeBlock {

        val read = stringReadGenerator(
            encoding = requireNotNull(function.returns.stringEncodingStrategy),
            call = scope.call,
            index = 0,
            memory = scope.memory,
            newName = scope::local,
        )

        return CodeBlock.builder()
            .add(read.statements)
            .addStatement("%L%L", returnKeyword, read.string)
            .build()
    }
}

internal class StringReadGenerator {
    operator fun invoke(
        encoding: StringEncodingStrategy,
        call: CodeBlock,
        index: Int,
        memory: CodeBlock,
        newName: (String) -> String,
    ): StringRead {

        val statements = CodeBlock.builder()
        val string = when (encoding) {
            StringEncodingStrategy.POINTER_AND_LENGTH -> CodeBlock.of(
                "%L.readUtf8String(%L, %L)",
                memory,
                Scalar.Integer.readFrom(call, index),
                Scalar.Integer.readFrom(call, index + 1),
            )
            StringEncodingStrategy.NULL_TERMINATED -> CodeBlock.of(
                "%L.readNullTerminatedUtf8String(%L)",
                memory,
                Scalar.Integer.readFrom(call, index),
            )
            StringEncodingStrategy.LENGTH_PREFIXED -> {
                val pointer = newName("pointer")
                statements.addStatement("val %N = %L", pointer, Scalar.Integer.readFrom(call, index))
                CodeBlock.of("%L.readUtf8String(%N + 4, %L.readInt(%N))", memory, pointer, memory, pointer)
            }
            StringEncodingStrategy.PACKED_POINTER_AND_LENGTH -> {
                val packed = newName("packed")
                statements.addStatement("val %N = %L", packed, Scalar.Long.readFrom(call, index))
                CodeBlock.of("%L.readUtf8String((%N ushr 32).toInt(), %N.toInt())", memory, packed, packed)
            }
        }

        return StringRead(statements.build(), string)
    }
}

internal data class StringRead(
    val statements: CodeBlock,
    val string: CodeBlock,
)
