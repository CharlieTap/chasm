package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.ArrayType
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.StructType
import io.github.charlietap.chasm.type.SubType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.VectorType
import io.github.charlietap.chasm.type.ext.asFunctionType

@InternalChasmApi
class PublicTypes(private val types: Types) {

    private var recursiveTypes = arrayOfNulls<RecursiveType>(types.size)

    fun definedType(id: Int): DefinedType {

        if (id !in 0 until types.size) {
            throw NoSuchElementException("the module has no such type")
        }

        val index = types.recursiveTypeIndex(id)
        val recursiveType = recursiveType(id - index)

        return DefinedType(recursiveType, index)
    }

    fun functionType(id: Int): FunctionType {
        return definedType(id).subType.compositeType.asFunctionType()
    }

    fun valueType(word: TypeWord): ValueType {
        return valueType(word, NO_RECURSIVE_TYPE)
    }

    fun referenceType(word: TypeWord): ReferenceType {
        return referenceType(word, NO_RECURSIVE_TYPE)
    }

    fun fieldType(word: TypeWord): FieldType {
        return fieldType(word, NO_RECURSIVE_TYPE)
    }

    fun globalType(word: TypeWord): GlobalType {
        return GlobalType(valueType(word.storage), mutability(word))
    }

    fun tableType(type: CanonicalTableType): TableType {
        return TableType(type.addressType, referenceType(type.referenceType), type.limits)
    }

    private fun recursiveType(first: Int): RecursiveType {

        if (types.size > recursiveTypes.size) {
            recursiveTypes = recursiveTypes.copyOf(types.size)
        }

        val existing = recursiveTypes[first]
        if (existing != null) {
            return existing
        }

        val pending = ArrayDeque<Int>()
        pending.addLast(first)

        while (pending.isNotEmpty()) {
            val next = pending.last()
            if (recursiveTypes[next] == null) {
                val pendingCount = pending.size
                addUnknownReferences(next, pending)
                if (pending.size == pendingCount) {
                    recursiveTypes[next] = createRecursiveType(next)
                }
            } else {
                pending.removeLast()
            }
        }

        return recursiveTypes[first]!!
    }

    private fun addUnknownReferences(
        first: Int,
        pending: ArrayDeque<Int>,
    ) {

        val end = first + types.subTypeCount(first)
        for (position in types.starts[first] until types.starts[end]) {

            val word = TypeWord(types.words[position])
            if (word.isConcrete && word.id < first) {
                val reference = word.id - types.recursiveTypeIndex(word.id)
                if (recursiveTypes[reference] == null) {
                    pending.addLast(reference)
                }
            }
        }
    }

    private fun createRecursiveType(first: Int): RecursiveType {
        return RecursiveType(
            List(types.subTypeCount(first)) { index ->
                subType(first + index, first)
            },
        )
    }

    private fun subType(
        id: Int,
        first: Int,
    ): SubType {

        val superType = types.superType(id)
        val superTypes = if (superType == Types.NO_SUPER_TYPE) emptyList() else listOf(concreteHeapType(superType, first))
        val compositeType = compositeType(id, first)

        return if (types.isFinal(id)) {
            SubType.Final(superTypes, compositeType)
        } else {
            SubType.Open(superTypes, compositeType)
        }
    }

    private fun compositeType(
        id: Int,
        first: Int,
    ): CompositeType {
        return when (types.compositeKind(id)) {
            CompositeKind.Function -> CompositeType.Function(functionType(id, first))
            CompositeKind.Struct -> CompositeType.Struct(structType(id, first))
            CompositeKind.Array -> CompositeType.Array(ArrayType(fieldType(types.field(id, 0), first)))
        }
    }

    private fun functionType(
        id: Int,
        first: Int,
    ): FunctionType {

        val params = List(types.parameterCount(id)) { index ->
            valueType(types.parameter(id, index), first)
        }
        val results = List(types.resultCount(id)) { index ->
            valueType(types.result(id, index), first)
        }

        return FunctionType(ResultType(params), ResultType(results))
    }

    private fun structType(
        id: Int,
        first: Int,
    ): StructType {
        return StructType(
            List(types.fieldCount(id)) { index ->
                fieldType(types.field(id, index), first)
            },
        )
    }

    private fun fieldType(
        word: TypeWord,
        first: Int,
    ): FieldType {

        val storage = word.storage
        val storageType = when (storage.bits) {
            TypeWord.I8 -> StorageType.Packed(PackedType.I8)
            TypeWord.I16 -> StorageType.Packed(PackedType.I16)
            else -> StorageType.Value(valueType(storage, first))
        }

        return FieldType(storageType, mutability(word))
    }

    private fun valueType(
        word: TypeWord,
        first: Int,
    ): ValueType {
        return when {
            word.isReference -> ValueType.Reference(referenceType(word, first))
            word.code == TypeWord.V128 -> ValueType.Vector(VectorType.V128)
            else -> ValueType.Number(numberType(word.code))
        }
    }

    private fun referenceType(
        word: TypeWord,
        first: Int,
    ): ReferenceType {

        val heapType = heapType(word, first)

        return if (word.isNullable) {
            ReferenceType.RefNull(heapType)
        } else {
            ReferenceType.Ref(heapType)
        }
    }

    private fun heapType(
        word: TypeWord,
        first: Int,
    ): HeapType {
        return if (word.isConcrete) {
            concreteHeapType(word.id, first)
        } else {
            abstractHeapType(word.code)
        }
    }

    private fun concreteHeapType(
        id: Int,
        first: Int,
    ): ConcreteHeapType {
        return if (id >= first) {
            ConcreteHeapType.RecursiveTypeIndex(id - first)
        } else {
            ConcreteHeapType.Defined(definedType(id))
        }
    }

    private fun mutability(word: TypeWord): Mutability {
        return if (word.isMutable) Mutability.Var else Mutability.Const
    }

    private companion object {
        const val NO_RECURSIVE_TYPE = Int.MAX_VALUE
    }
}
