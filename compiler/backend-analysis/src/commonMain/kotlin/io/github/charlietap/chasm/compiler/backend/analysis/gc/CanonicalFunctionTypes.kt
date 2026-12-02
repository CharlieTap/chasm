package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class CanonicalFunctionTypes(
    private val rttKeys: RttKeys,
) {
    fun key(type: FunctionType): String {
        return buildString {
            type.params.types.forEach { parameter -> append(valueKey(parameter)).append(',') }
            append('>')
            type.results.types.forEach { result -> append(valueKey(result)).append(',') }
        }
    }

    private fun valueKey(type: ValueType): String {
        return when (type) {
            is ValueType.Reference -> referenceKey(type.referenceType)
            else -> type.toString()
        }
    }

    private fun referenceKey(type: ReferenceType): String {

        val nullability = if (type is ReferenceType.RefNull) "null " else ""
        val heapKey = when (val heapType = type.heapType) {
            is ConcreteHeapType.Defined -> rttKeys.key(heapType.definedType)
            is AbstractHeapType -> heapType.toString()
            is ConcreteHeapType.TypeIndex, is ConcreteHeapType.RecursiveTypeIndex -> error("$heapType was not resolved to its definition")
        }

        return nullability + heapKey
    }
}
