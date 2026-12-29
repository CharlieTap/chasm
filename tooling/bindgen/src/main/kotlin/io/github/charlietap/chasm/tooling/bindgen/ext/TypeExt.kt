package io.github.charlietap.chasm.tooling.bindgen.ext

import com.squareup.kotlinpoet.ANY
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.DOUBLE
import com.squareup.kotlinpoet.FLOAT
import com.squareup.kotlinpoet.INT
import com.squareup.kotlinpoet.LONG
import com.squareup.kotlinpoet.STRING
import com.squareup.kotlinpoet.TypeName
import com.squareup.kotlinpoet.UNIT
import io.github.charlietap.chasm.tooling.bindgen.Aggregate
import io.github.charlietap.chasm.tooling.bindgen.AnyReferenceType
import io.github.charlietap.chasm.tooling.bindgen.Scalar
import io.github.charlietap.chasm.tooling.bindgen.Type

internal fun Type.asTypeName(packageName: String): TypeName {
    return when (this) {
        Scalar.Integer -> INT
        Scalar.Long -> LONG
        Scalar.Float -> FLOAT
        Scalar.Double -> DOUBLE
        Scalar.String -> STRING
        Scalar.Unit -> UNIT
        is AnyReferenceType -> ANY.copy(nullable = nullable)
        is Aggregate -> ClassName(packageName, generated.name)
        else -> throw UnsupportedOperationException("Unknown type: $this")
    }
}
