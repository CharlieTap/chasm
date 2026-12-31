package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
const val MAX_SUB_TYPE_DEPTH = 63

@InternalChasmApi
class Types internal constructor() {

    var size = 0
        internal set

    internal var words = IntArray(256)
    internal var end = 0
    internal var starts = IntArray(65)
    internal var recursiveTypeIndexes = IntArray(64)
    internal var subTypeCounts = IntArray(64)
    internal var superTypes = IntArray(64)
    internal var superTypeStarts = IntArray(65)

    fun compositeKind(id: Int): CompositeKind {
        return CompositeKind.entries[words[starts[id]] and KIND]
    }

    fun isFinal(id: Int): Boolean {
        return (words[starts[id]] and FINAL) != 0
    }

    fun superType(id: Int): Int {
        val word = TypeWord(words[starts[id] + 1])
        return if (word.isConcrete) word.id else NO_SUPER_TYPE
    }

    fun depth(id: Int): Int {
        return superTypeStarts[id + 1] - superTypeStarts[id] - 1
    }

    fun recursiveTypeIndex(id: Int): Int {
        return recursiveTypeIndexes[id]
    }

    fun subTypeCount(id: Int): Int {
        return subTypeCounts[id]
    }

    fun parameterCount(id: Int): Int {
        return words[starts[id] + 2]
    }

    fun parameter(
        id: Int,
        index: Int,
    ): TypeWord {
        return TypeWord(words[starts[id] + 3 + index])
    }

    fun resultCount(id: Int): Int {
        return starts[id + 1] - starts[id] - 3 - parameterCount(id)
    }

    fun result(
        id: Int,
        index: Int,
    ): TypeWord {
        return TypeWord(words[starts[id] + 3 + parameterCount(id) + index])
    }

    fun functionType(id: Int): CanonicalFunctionType {

        val parameters = starts[id] + 3
        val results = parameters + parameterCount(id)

        return CanonicalFunctionType(
            parameters = CanonicalResultType(words.copyOfRange(parameters, results)),
            results = CanonicalResultType(words.copyOfRange(results, starts[id + 1])),
        )
    }

    fun fieldCount(id: Int): Int {
        return starts[id + 1] - starts[id] - 2
    }

    fun field(
        id: Int,
        index: Int,
    ): TypeWord {
        return TypeWord(words[starts[id] + 2 + index])
    }

    fun isSubType(
        sub: Int,
        sup: Int,
    ): Boolean {
        val depth = depth(sup)
        return depth(sub) >= depth && superTypes[superTypeStarts[sub] + depth] == sup
    }

    fun matches(
        sub: TypeWord,
        sup: TypeWord,
    ): Boolean {
        return when {
            sub == sup -> true
            sub == TypeWord.Bottom -> true
            !sub.isReference || !sup.isReference -> false
            sub.isNullable && !sup.isNullable -> false
            sub.isConcrete && sup.isConcrete -> isSubType(sub.id, sup.id)
            sub.isConcrete -> abstractMatches(compositeKind(sub.id).top, sup.code)
            sup.isConcrete -> sub.code == TypeCode.BOTTOM || sub.code == compositeKind(sup.id).bottom
            else -> abstractMatches(sub.code, sup.code)
        }
    }

    fun matchesField(
        sub: TypeWord,
        sup: TypeWord,
    ): Boolean {
        return if (sub.isMutable || sup.isMutable) sub == sup else matches(sub, sup)
    }

    fun matchesComposite(
        sub: Int,
        sup: Int,
    ): Boolean {

        val kind = compositeKind(sub)
        if (kind != compositeKind(sup)) {
            return false
        }

        return when (kind) {
            CompositeKind.Function -> matchesFunction(sub, sup)
            CompositeKind.Struct -> fieldCount(sub) >= fieldCount(sup) && matchesFields(sub, sup)
            CompositeKind.Array -> matchesFields(sub, sup)
        }
    }

    fun extendsSuperType(id: Int): Boolean {
        val superType = superType(id)
        return superType == NO_SUPER_TYPE || !isFinal(superType) && matchesComposite(id, superType)
    }

    private fun matchesFunction(
        sub: Int,
        sup: Int,
    ): Boolean {

        val parameters = parameterCount(sub)
        val results = resultCount(sub)
        if (parameters != parameterCount(sup) || results != resultCount(sup)) {
            return false
        }

        for (index in 0 until parameters) {
            if (!matches(parameter(sup, index), parameter(sub, index))) {
                return false
            }
        }
        for (index in 0 until results) {
            if (!matches(result(sub, index), result(sup, index))) {
                return false
            }
        }

        return true
    }

    private fun matchesFields(
        sub: Int,
        sup: Int,
    ): Boolean {
        for (index in 0 until fieldCount(sup)) {
            if (!matchesField(field(sub, index), field(sup, index))) {
                return false
            }
        }
        return true
    }

    fun isValueType(word: TypeWord): Boolean {
        return isValueType(word, size)
    }

    internal fun isValueType(
        word: TypeWord,
        end: Int,
    ): Boolean {
        return when {
            word.isConcrete -> word == TypeWord.concrete(word.id, word.isNullable) && word.id < end
            word.isReference -> word == TypeWord.abstract(word.code, word.isNullable) && word.code in TypeCode.EXN..TypeCode.NO_EXN
            else -> word.bits in TypeCode.V128..TypeCode.I32
        }
    }

    fun recursiveTypes(): IntArray {

        val recursiveTypes = IntArray(size)
        var count = 0
        var first = 0
        while (first < size) {
            recursiveTypes[count++] = first
            first += subTypeCount(first)
        }

        return recursiveTypes.copyOf(count)
    }

    fun toInts(): IntArray {

        val ints = IntArray(3 + 2 * size + end)
        ints[0] = size
        ints[1] = end
        subTypeCounts.copyInto(ints, 2, 0, size)
        starts.copyInto(ints, 2 + size, 0, size + 1)
        words.copyInto(ints, 3 + 2 * size, 0, end)

        return ints
    }

    override fun equals(other: Any?): Boolean {
        return this === other || other is Types && toInts().contentEquals(other.toInts())
    }

    override fun hashCode(): Int {
        return toInts().contentHashCode()
    }

    internal fun appendSuperTypes(id: Int) {

        val superType = superType(id)
        val inherited = if (superType == NO_SUPER_TYPE) 0 else depth(superType) + 1
        val from = superTypeStarts[id]
        val to = from + inherited + 1
        if (to > superTypes.size) {
            superTypes = superTypes.copyOf(maxOf(to, superTypes.size * 2))
        }

        if (inherited > 0) {
            val superTypeFrom = superTypeStarts[superType]
            superTypes.copyInto(superTypes, from, superTypeFrom, superTypeFrom + inherited)
        }
        superTypes[to - 1] = id
        superTypeStarts[id + 1] = to
    }

    @InternalChasmApi
    companion object {
        const val NO_TYPE = -1
        const val NO_SUPER_TYPE = -1
        internal const val KIND = 3
        internal const val FINAL = 4

        fun read(ints: IntArray): Types? {
            return TypesReader(ints).read()
        }

        internal fun abstractMatches(
            sub: Int,
            sup: Int,
        ): Boolean {
            return sub == sup || when (sub) {
                TypeCode.BOTTOM -> true
                TypeCode.I31, TypeCode.STRUCT, TypeCode.ARRAY -> sup == TypeCode.EQ || sup == TypeCode.ANY
                TypeCode.EQ -> sup == TypeCode.ANY
                TypeCode.NONE ->
                    sup == TypeCode.I31 || sup == TypeCode.STRUCT || sup == TypeCode.ARRAY ||
                        sup == TypeCode.EQ || sup == TypeCode.ANY
                TypeCode.NO_FUNC -> sup == TypeCode.FUNC
                TypeCode.NO_EXTERN -> sup == TypeCode.EXTERN
                TypeCode.NO_EXN -> sup == TypeCode.EXN
                else -> false
            }
        }
    }
}
