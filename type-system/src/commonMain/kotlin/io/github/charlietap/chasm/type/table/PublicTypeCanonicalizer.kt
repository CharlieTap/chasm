package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.SubType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class PublicTypeCanonicalizer(private val canonicalizer: TypeCanonicalizer) {

    fun id(type: DefinedType): Int {
        return subTypeId(type, recursiveType(type.recursiveType))
    }

    fun word(type: ValueType): TypeWord {
        return word(type, ::closedId)
    }

    fun word(type: ReferenceType): TypeWord {
        return word(type, ::closedId)
    }

    private fun subTypeId(
        type: DefinedType,
        first: Int,
    ): Int {

        require(type.recursiveTypeIndex in type.recursiveType.subTypes.indices) { "a defined type names a sub type its recursive type does not have" }

        return first + type.recursiveTypeIndex
    }

    private fun closedId(type: ConcreteHeapType): Int {
        return when (type) {
            is ConcreteHeapType.Defined -> id(type.definedType)
            is ConcreteHeapType.RecursiveTypeIndex -> throw IllegalArgumentException("a recursive type index has no meaning outside a recursive type")
        }
    }

    private fun recursiveType(root: RecursiveType): Int {

        val ids = HashMap<Identity, Int>()
        val pending = ArrayDeque<RecursiveType>()
        pending.addLast(root)

        while (pending.isNotEmpty()) {
            val next = pending.last()
            if (Identity(next) in ids) {
                pending.removeLast()
            } else {
                val unknown = references(next).filter { reference -> Identity(reference) !in ids }
                pending.addAll(unknown)
                if (unknown.isEmpty()) {
                    ids[Identity(next)] = canonicalize(next, ids)
                }
            }
        }

        return ids.getValue(Identity(root))
    }

    private fun references(type: RecursiveType): List<RecursiveType> {
        return type.subTypes
            .flatMap(::heapTypes)
            .filterIsInstance<ConcreteHeapType.Defined>()
            .map { heapType -> heapType.definedType.recursiveType }
    }

    private fun heapTypes(type: SubType): List<HeapType> {

        val valueTypes = when (val compositeType = type.compositeType) {
            is CompositeType.Function -> compositeType.functionType.params.types + compositeType.functionType.results.types
            is CompositeType.Struct -> compositeType.structType.fields.mapNotNull(::valueType)
            is CompositeType.Array -> listOfNotNull(valueType(compositeType.arrayType.fieldType))
        }

        return type.superTypes + valueTypes
            .filterIsInstance<ValueType.Reference>()
            .map { valueType -> valueType.referenceType.heapType }
    }

    private fun valueType(type: FieldType): ValueType? {
        return (type.storageType as? StorageType.Value)?.type
    }

    private fun canonicalize(
        type: RecursiveType,
        ids: Map<Identity, Int>,
    ): Int {

        val first = canonicalizer.types.size
        val resolve = { heapType: ConcreteHeapType ->
            when (heapType) {
                is ConcreteHeapType.Defined -> subTypeId(heapType.definedType, ids.getValue(Identity(heapType.definedType.recursiveType)))
                is ConcreteHeapType.RecursiveTypeIndex -> {
                    if (heapType.index in type.subTypes.indices) {
                        first + heapType.index
                    } else {
                        TypeWord.UNKNOWN_ID
                    }
                }
            }
        }

        val id = canonicalizer.recursiveType(type.subTypes.size) {
            type.subTypes.forEach { subType ->
                write(subType, resolve)
            }
        }
        require(id != Types.NO_TYPE) { "the type is not valid: ${canonicalizer.rejection}" }

        for (subType in id until id + type.subTypes.size) {
            require(canonicalizer.types.extendsSuperType(subType)) { "a sub type does not match its super type" }
        }

        return id
    }

    private fun RecursiveTypeWriter.write(
        type: SubType,
        resolve: (ConcreteHeapType) -> Int,
    ) {

        if (type.superTypes.size > 1) {
            reject(Rejection.TooManySuperTypes)
        }

        val final = type is SubType.Final
        val superType = when (val heapType = type.superTypes.firstOrNull()) {
            null -> Types.NO_SUPER_TYPE
            is AbstractHeapType -> TypeWord.UNKNOWN_ID
            is ConcreteHeapType -> resolve(heapType)
        }

        when (val compositeType = type.compositeType) {
            is CompositeType.Function -> {
                val functionType = compositeType.functionType
                subType(CompositeKind.Function, final, superType) {
                    parameterCount(functionType.params.types.size)
                    functionType.params.types.forEach { param -> type(word(param, resolve)) }
                    functionType.results.types.forEach { result -> type(word(result, resolve)) }
                }
            }
            is CompositeType.Struct -> {
                subType(CompositeKind.Struct, final, superType) {
                    compositeType.structType.fields.forEach { field -> type(word(field, resolve)) }
                }
            }
            is CompositeType.Array -> {
                subType(CompositeKind.Array, final, superType) {
                    type(word(compositeType.arrayType.fieldType, resolve))
                }
            }
        }
    }

    private inline fun word(
        type: FieldType,
        resolve: (ConcreteHeapType) -> Int,
    ): TypeWord {

        val word = when (val storageType = type.storageType) {
            is StorageType.Packed -> TypeWord.number(storageType.type.code)
            is StorageType.Value -> word(storageType.type, resolve)
        }

        return if (type.mutability == Mutability.Var) word.mutable() else word
    }

    private inline fun word(
        type: ValueType,
        resolve: (ConcreteHeapType) -> Int,
    ): TypeWord {
        return when (type) {
            is ValueType.Number -> TypeWord.number(type.numberType.code)
            is ValueType.Vector -> TypeWord.V128
            is ValueType.Reference -> word(type.referenceType, resolve)
        }
    }

    private inline fun word(
        type: ReferenceType,
        resolve: (ConcreteHeapType) -> Int,
    ): TypeWord {

        val nullable = type is ReferenceType.RefNull

        return when (val heapType = type.heapType) {
            is AbstractHeapType -> TypeWord.abstract(heapType.code, nullable)
            is ConcreteHeapType -> TypeWord.concrete(resolve(heapType), nullable)
        }
    }

    private class Identity(val type: RecursiveType) {

        override fun equals(other: Any?): Boolean {
            return other is Identity && other.type === type
        }

        override fun hashCode(): Int {
            return identityHashCode(type)
        }
    }
}
