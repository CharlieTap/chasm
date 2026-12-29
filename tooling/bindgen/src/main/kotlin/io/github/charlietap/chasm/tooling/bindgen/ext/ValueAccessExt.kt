package io.github.charlietap.chasm.tooling.bindgen.ext

import com.squareup.kotlinpoet.ANY
import com.squareup.kotlinpoet.CodeBlock
import io.github.charlietap.chasm.tooling.bindgen.AnyReferenceType
import io.github.charlietap.chasm.tooling.bindgen.Scalar
import io.github.charlietap.chasm.tooling.bindgen.Type

internal val Type.accessorSuffix: String
    get() {
        return when (this) {
            Scalar.Integer -> "I32"
            Scalar.Long -> "I64"
            Scalar.Float -> "F32"
            Scalar.Double -> "F64"
            is AnyReferenceType -> "Reference"
            else -> error("Cannot pass $this as a wasm value")
        }
    }

internal fun Type.readFrom(
    call: CodeBlock,
    index: Int,
): CodeBlock {

    val value = CodeBlock.of("%L.read%L(%L)", call, accessorSuffix, index)

    return if (this is AnyReferenceType && !nullable) {
        CodeBlock.of("%L as %T", value, ANY)
    } else {
        value
    }
}

internal fun Type.writeTo(
    call: CodeBlock,
    index: Int,
    value: CodeBlock,
): CodeBlock {
    return CodeBlock.of("%L.write%L(%L, %L)", call, accessorSuffix, index, value)
}
