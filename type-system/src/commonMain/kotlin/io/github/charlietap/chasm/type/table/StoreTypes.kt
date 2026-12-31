package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class StoreTypes(
    private val canonicalizer: TypeCanonicalizer = TypeCanonicalizer(),
) {

    private val publicTypes = PublicTypeCanonicalizer(canonicalizer)

    val table: Types
        get() = canonicalizer.types

    fun allocate(types: ModuleTypes): InstanceTypes? {

        if (!canonicalizer.hasRoom(types.types.size)) {
            return null
        }

        return InstanceTypes(types, canonicalizer.addAll(types.types))
    }

    fun rtt(type: DefinedType): RTT {
        return RTT(publicTypes.id(type))
    }

    fun word(type: ValueType): TypeWord {
        return publicTypes.word(type)
    }

    fun word(type: ReferenceType): TypeWord {
        return publicTypes.word(type)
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
