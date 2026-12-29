package io.github.charlietap.chasm.tooling.bindgen.ext

import io.github.charlietap.chasm.tooling.bindgen.AnyReferenceType
import io.github.charlietap.chasm.tooling.bindgen.Scalar
import io.github.charlietap.chasm.tooling.bindgen.Type
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.ext.arrayType
import io.github.charlietap.chasm.type.ext.structType

internal fun ValueType.asType(): Type {
    return when (this) {
        is ValueType.Number -> when (this.numberType) {
            NumberType.I32 -> Scalar.Integer
            NumberType.I64 -> Scalar.Long
            NumberType.F32 -> Scalar.Float
            NumberType.F64 -> Scalar.Double
        }
        is ValueType.Reference -> referenceType.asType()
        is ValueType.Bottom,
        is ValueType.Vector,
        -> throw IllegalStateException("Cannot convert $this to Type")
    }
}

private fun ReferenceType.asType(): Type {

    check(heapType.passesAsAny) {
        "Cannot pass a reference of heap type $heapType through a generated binding"
    }

    return AnyReferenceType(nullable = this is ReferenceType.RefNull)
}

private val HeapType.passesAsAny: Boolean
    get() {

        val definedType = (this as? ConcreteHeapType.Defined)?.definedType

        return this in ABSTRACT_HEAP_TYPES_PASSED_AS_ANY ||
            definedType?.structType() != null ||
            definedType?.arrayType() != null
    }

private val ABSTRACT_HEAP_TYPES_PASSED_AS_ANY: Set<HeapType> = setOf(
    AbstractHeapType.Any,
    AbstractHeapType.Eq,
    AbstractHeapType.Struct,
    AbstractHeapType.Array,
    AbstractHeapType.I31,
    AbstractHeapType.None,
    AbstractHeapType.Extern,
    AbstractHeapType.NoExtern,
)
