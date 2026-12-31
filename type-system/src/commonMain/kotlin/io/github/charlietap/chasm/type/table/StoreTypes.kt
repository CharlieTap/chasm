package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class StoreTypes(
    private val canonicalizer: TypeCanonicalizer = TypeCanonicalizer(),
) {

    private val publicTypeCanonicalizer = PublicTypeCanonicalizer(canonicalizer)

    val table: Types
        get() = canonicalizer.types

    val publicTypes = PublicTypes(canonicalizer.types)

    fun allocate(types: ModuleTypes): InstanceTypes? {

        if (!canonicalizer.hasRoom(types.types.size)) {
            return null
        }

        return InstanceTypes(types, canonicalizer.addAll(types.types))
    }

    fun rtt(type: DefinedType): RTT {
        return RTT(publicTypeCanonicalizer.id(type))
    }

    fun word(type: ValueType): TypeWord {
        return publicTypeCanonicalizer.word(type)
    }

    fun word(type: ReferenceType): TypeWord {
        return publicTypeCanonicalizer.word(type)
    }

    fun word(type: GlobalType): TypeWord {

        val word = word(type.valueType)

        return if (type.mutability == Mutability.Var) word.mutable() else word
    }

    fun tableType(type: TableType): CanonicalTableType {
        return CanonicalTableType(type.addressType, word(type.referenceType), type.limits)
    }

    fun isSubType(
        sub: RTT,
        sup: RTT,
    ): Boolean {
        return table.isSubType(sub.value, sup.value)
    }

    fun matches(
        sub: TypeWord,
        sup: TypeWord,
    ): Boolean {
        return table.matches(sub, sup)
    }
}
