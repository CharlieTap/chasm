package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.TypeGroupKey
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import java.nio.ByteBuffer
import java.security.MessageDigest

@InternalChasmApi
class TypeNames(
    private val types: Types,
) {
    private val recursiveTypes = types.recursiveTypes()
    private val high = LongArray(types.size)
    private val low = LongArray(types.size)
    private val digest = MessageDigest.getInstance("SHA-256")
    private val pending = ByteBuffer.allocate(BUFFER_BYTES)

    init {
        recursiveTypes.forEach(::name)
    }

    fun key(id: Int): String {
        return TypeGroupKey.memberKey(groupKey(id).text(), types.recursiveTypeIndex(id))
    }

    fun groupKeys(): List<TypeGroupKey> {
        return recursiveTypes.map(::groupKey)
    }

    private fun groupKey(id: Int): TypeGroupKey {
        val first = id - types.recursiveTypeIndex(id)
        return TypeGroupKey(high[first], low[first])
    }

    private fun name(first: Int) {

        val end = first + types.subTypeCount(first)

        add(FORMAT_VERSION)
        add(end - first)
        for (id in first until end) {
            subType(id, first)
        }
        flush()

        val hash = ByteBuffer.wrap(digest.digest())
        high[first] = hash.getLong()
        low[first] = hash.getLong()
    }

    private fun subType(
        id: Int,
        first: Int,
    ) {

        val superType = types.superType(id)

        add(types.compositeKind(id).ordinal)
        add(if (types.isFinal(id)) 1 else 0)
        word(if (superType == Types.NO_SUPER_TYPE) TypeWord.Absent else TypeWord.concrete(superType, nullable = false), first)

        when (types.compositeKind(id)) {
            CompositeKind.Function -> {
                add(types.parameterCount(id))
                for (index in 0 until types.parameterCount(id)) {
                    word(types.parameter(id, index), first)
                }
                add(types.resultCount(id))
                for (index in 0 until types.resultCount(id)) {
                    word(types.result(id, index), first)
                }
            }
            CompositeKind.Struct, CompositeKind.Array -> {
                add(types.fieldCount(id))
                for (index in 0 until types.fieldCount(id)) {
                    word(types.field(id, index), first)
                }
            }
        }
    }

    private fun word(
        word: TypeWord,
        first: Int,
    ) {

        if (!word.isConcrete) {
            return add(word.bits)
        }

        val recursiveTypeIndex = types.recursiveTypeIndex(word.id)
        val referenced = word.id - recursiveTypeIndex

        add(word.withId(recursiveTypeIndex).bits)
        if (referenced == first) {
            add(INTERNAL)
        } else {
            add(EXTERNAL)
            add(high[referenced])
            add(low[referenced])
        }
    }

    private fun add(value: Int) {
        reserve(Int.SIZE_BYTES)
        pending.putInt(value)
    }

    private fun add(value: Long) {
        reserve(Long.SIZE_BYTES)
        pending.putLong(value)
    }

    private fun reserve(bytes: Int) {
        if (pending.remaining() < bytes) {
            flush()
        }
    }

    private fun flush() {
        digest.update(pending.array(), 0, pending.position())
        pending.clear()
    }

    private companion object {
        const val FORMAT_VERSION = 3
        const val INTERNAL = 0
        const val EXTERNAL = 1
        const val BUFFER_BYTES = 4_096
    }
}
