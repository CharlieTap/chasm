package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.HeapType
import java.util.IdentityHashMap

@InternalChasmApi
class DefinedTypeIndices(
    private val types: List<DefinedType>,
) {

    private val indices = IdentityHashMap<DefinedType, Int>()

    init {
        types.forEachIndexed { index, type -> indices[type] = index }
    }

    fun index(type: DefinedType): Int {

        val known = indices[type]
        if (known != null) {
            return known
        }

        val index = type.typeIndex
        require(index in types.indices && types[index] == type) {
            "a heap type names a type the module does not define"
        }

        return index
    }
}

@InternalChasmApi
class HeapTypeEncoder(
    private val indices: DefinedTypeIndices,
) {

    fun encode(type: HeapType): Long {
        return when (type) {
            is ConcreteHeapType.TypeIndex -> pack(TYPE_INDEX_HEAP_TYPE, type.index)
            is ConcreteHeapType.RecursiveTypeIndex -> pack(RECURSIVE_TYPE_INDEX_HEAP_TYPE, type.index)
            is ConcreteHeapType.Defined -> pack(DEFINED_HEAP_TYPE, indices.index(type.definedType))
            is AbstractHeapType -> pack(ABSTRACT_HEAP_TYPE, ABSTRACT_HEAP_TYPES.indexOf(type))
        }
    }

    private fun pack(
        kind: Int,
        value: Int,
    ): Long {
        return (kind.toLong() shl 32) or (value.toLong() and UNSIGNED_INT)
    }
}

@InternalChasmApi
class HeapTypeDecoder {

    fun decode(
        code: Long,
        types: List<DefinedType>,
    ): HeapType {

        val kind = (code ushr 32).toInt()
        val value = code.toInt()

        return when (kind) {
            ABSTRACT_HEAP_TYPE -> {
                if (value !in ABSTRACT_HEAP_TYPES.indices) {
                    throw MalformedModuleTableException("unknown abstract heap type $value")
                }
                ABSTRACT_HEAP_TYPES[value]
            }
            TYPE_INDEX_HEAP_TYPE -> ConcreteHeapType.TypeIndex(value)
            RECURSIVE_TYPE_INDEX_HEAP_TYPE -> ConcreteHeapType.RecursiveTypeIndex(value)
            DEFINED_HEAP_TYPE -> {
                if (value !in types.indices) {
                    throw MalformedModuleTableException("a heap type names type $value, which is not read yet")
                }
                ConcreteHeapType.Defined(types[value])
            }
            else -> throw MalformedModuleTableException("unknown heap type kind $kind")
        }
    }
}

private const val ABSTRACT_HEAP_TYPE = 0
private const val TYPE_INDEX_HEAP_TYPE = 1
private const val RECURSIVE_TYPE_INDEX_HEAP_TYPE = 2
private const val DEFINED_HEAP_TYPE = 3

private val ABSTRACT_HEAP_TYPES: List<AbstractHeapType> = listOf(
    AbstractHeapType.Func,
    AbstractHeapType.NoFunc,
    AbstractHeapType.Extern,
    AbstractHeapType.NoExtern,
    AbstractHeapType.Any,
    AbstractHeapType.Eq,
    AbstractHeapType.I31,
    AbstractHeapType.Struct,
    AbstractHeapType.Array,
    AbstractHeapType.None,
    AbstractHeapType.Exception,
    AbstractHeapType.NoException,
)
