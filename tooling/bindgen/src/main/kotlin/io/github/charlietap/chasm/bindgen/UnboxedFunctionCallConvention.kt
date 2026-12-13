package io.github.charlietap.chasm.bindgen

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.MemberName
import com.squareup.kotlinpoet.PropertySpec
import io.github.charlietap.chasm.type.PackedType

internal class UnboxedFunctionCallConvention {

    fun reservedNames(functions: List<Function>): List<String> {
        return functions.flatMap(Function::gcArrayTypeIndices).map(::gcArrayTypePropertyName)
    }

    fun properties(functions: List<Function>): List<PropertySpec> {
        return functions.flatMap(Function::gcArrayTypeIndices)
            .distinct()
            .sorted()
            .map { typeIndex ->
                PropertySpec.builder(gcArrayTypePropertyName(typeIndex), HOST_GC_TYPE_CLASS_NAME)
                    .addModifiers(KModifier.PRIVATE)
                    .initializer("%M(instance, %L)", RUNTIME_TYPE, typeIndex)
                    .build()
            }
    }

    fun argumentAssignment(
        function: Function,
        index: Int,
        type: Type,
        value: CodeBlock,
    ): CodeBlock {

        val argument = if (type.isReference) {
            valueToReference(value, type)
        } else {
            value
        }

        return CodeBlock.builder()
            .addStatement("%N.%L(%L, %L)", unboxedCallPropertyName(function), writer(type), index, argument)
            .build()
    }

    fun stringArrayAllocation(
        array: String,
        value: String,
        encoding: GcArrayString,
    ): CodeBlock {

        val contents = when (encoding.elementType) {
            PackedType.I16 -> CodeBlock.of("%L.toCharArray()", value)
            PackedType.I8 -> CodeBlock.of("%L.encodeToByteArray()", value)
        }

        return CodeBlock.builder()
            .addStatement(
                "val %L = %M(store, %N, %L)",
                array,
                UNSAFE_ALLOCATE_ARRAY,
                gcArrayTypePropertyName(encoding.typeIndex),
                contents,
            )
            .build()
    }

    fun invocation(function: Function): CodeBlock {
        return CodeBlock.builder()
            .addStatement(
                "%N.invoke().%M(%S)",
                unboxedCallPropertyName(function),
                CHASM_EXPECT,
                "Failed to invoke function ${function.name}",
            )
            .build()
    }

    fun result(
        function: Function,
        index: Int,
        type: Type,
    ): CodeBlock {
        return if (type.isReference) {
            referenceToValue(CodeBlock.of("%N.takeReference(%L)", unboxedCallPropertyName(function), index), type)
        } else {
            CodeBlock.of("%N.%L(%L)", unboxedCallPropertyName(function), reader(type), index)
        }
    }

    fun stringArrayResult(
        function: Function,
        encoding: StringEncodingStrategy,
    ): CodeBlock {

        val array = CodeBlock.of("%N.takeReference(0) as %T", unboxedCallPropertyName(function), ARRAY_REFERENCE_CLASS_NAME)

        return when (encoding) {
            StringEncodingStrategy.GC_UTF16_ARRAY -> CodeBlock.of("%M(%L).concatToString()", UNSAFE_BORROW_CHARS, array)
            StringEncodingStrategy.GC_UTF8_ARRAY -> CodeBlock.of("%M(%L).decodeToString()", UNSAFE_BORROW_BYTES, array)
            else -> error("$encoding does not store strings in GC arrays")
        }
    }

    private fun writer(type: Type): String {
        return when (type) {
            Scalar.Integer -> "writeI32"
            Scalar.Long -> "writeI64"
            Scalar.Float -> "writeF32"
            Scalar.Double -> "writeF64"
            is StructViewType,
            is ArrayReferenceType,
            is AnyReferenceType,
            -> "writeReference"
            else -> error("Cannot write $type to a call")
        }
    }

    private fun reader(type: Type): String {
        return when (type) {
            Scalar.Integer -> "readI32"
            Scalar.Long -> "readI64"
            Scalar.Float -> "readF32"
            Scalar.Double -> "readF64"
            else -> error("Cannot read $type from a call")
        }
    }
}

private val HOST_GC_TYPE_CLASS_NAME = ClassName("io.github.charlietap.chasm.host", "HostGcType")
private val RUNTIME_TYPE = MemberName("io.github.charlietap.chasm.embedding.reference", "runtimeType")
private val UNSAFE_ALLOCATE_ARRAY = MemberName(COMPILED_PACKAGE, "unsafeAllocateArray")
private val UNSAFE_BORROW_CHARS = MemberName(COMPILED_PACKAGE, "unsafeBorrowChars")
private val UNSAFE_BORROW_BYTES = MemberName(COMPILED_PACKAGE, "unsafeBorrowBytes")
