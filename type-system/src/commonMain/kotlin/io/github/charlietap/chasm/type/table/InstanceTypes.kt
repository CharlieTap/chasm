package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class InstanceTypes(
    private val types: ModuleTypes,
    private val rtts: IntArray,
) {

    val count: Int
        get() = types.count

    fun rtt(typeIndex: Int): RTT {
        return RTT(rtts[types.id(typeIndex)])
    }

    fun instantiate(word: TypeWord): TypeWord {
        return if (word.isConcrete) word.withId(rtts[word.id]) else word
    }

    fun instantiate(type: CanonicalTableType): CanonicalTableType {
        return type.copy(referenceType = instantiate(type.referenceType))
    }
}
