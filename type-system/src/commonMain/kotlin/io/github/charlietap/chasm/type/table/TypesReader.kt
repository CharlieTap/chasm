package io.github.charlietap.chasm.type.table

internal class TypesReader(private val ints: IntArray) {

    private val types = Types()

    fun read(): Types? {

        if (!hasValidLength()) {
            return null
        }

        val size = ints[0]
        types.size = size
        types.end = ints[1]
        types.subTypeCounts = ints.copyOfRange(2, 2 + size)
        types.starts = ints.copyOfRange(2 + size, 3 + 2 * size)
        types.words = ints.copyOfRange(3 + 2 * size, ints.size)
        types.recursiveTypeIndexes = IntArray(size)
        types.superTypes = IntArray(size)
        types.superTypeStarts = IntArray(size + 1)

        return if (hasValidStarts() && readRecursiveTypes()) types else null
    }

    private fun hasValidLength(): Boolean {

        if (ints.size < 3) {
            return false
        }

        val size = ints[0]
        val end = ints[1]
        return size in 0..TypeWord.MAX_ID && end >= 0 && 3L + 2L * size + end == ints.size.toLong()
    }

    private fun hasValidStarts(): Boolean {

        if (types.starts[0] != 0 || types.starts[types.size] != types.end) {
            return false
        }

        for (id in 0 until types.size) {
            if (types.starts[id + 1] !in types.starts[id] + 2..types.end) {
                return false
            }
        }

        return true
    }

    private fun readRecursiveTypes(): Boolean {

        var first = 0

        while (first < types.size) {

            val subTypeCount = types.subTypeCounts[first]
            if (subTypeCount !in 1..types.size - first) {
                return false
            }

            val end = first + subTypeCount
            for (id in first until end) {
                if (types.subTypeCounts[id] != subTypeCount || !isValidRow(id, end)) {
                    return false
                }
                types.recursiveTypeIndexes[id] = id - first
                types.appendSuperTypes(id)
            }

            first = end
        }

        return true
    }

    private fun isValidRow(
        id: Int,
        end: Int,
    ): Boolean {
        return isValidHeader(types.words[types.starts[id]]) && isValidSuperType(id) && isValidComposite(id, end)
    }

    private fun isValidHeader(header: Int): Boolean {
        return (header and Types.FINAL.inv()) in CompositeKind.entries.indices
    }

    private fun isValidSuperType(id: Int): Boolean {

        val word = TypeWord(types.words[types.starts[id] + 1])
        if (word == TypeWord.Absent) {
            return true
        }

        return word == TypeWord.concrete(word.id, nullable = false) && word.id < id && types.depth(word.id) < MAX_SUB_TYPE_DEPTH
    }

    private fun isValidComposite(
        id: Int,
        end: Int,
    ): Boolean {

        val from = types.starts[id] + 2
        val to = types.starts[id + 1]

        return when (types.compositeKind(id)) {
            CompositeKind.Function -> from < to && types.words[from] in 0 until to - from && areValidValues(from + 1, to, end)
            CompositeKind.Struct -> areValidFields(from, to, end)
            CompositeKind.Array -> to - from == 1 && areValidFields(from, to, end)
        }
    }

    private fun areValidValues(
        from: Int,
        to: Int,
        end: Int,
    ): Boolean {
        for (position in from until to) {
            if (!isValidValue(TypeWord(types.words[position]), end)) {
                return false
            }
        }
        return true
    }

    private fun areValidFields(
        from: Int,
        to: Int,
        end: Int,
    ): Boolean {
        for (position in from until to) {
            val storage = TypeWord(types.words[position]).storage
            if (storage.bits != TypeWord.I8 && storage.bits != TypeWord.I16 && !isValidValue(storage, end)) {
                return false
            }
        }
        return true
    }

    private fun isValidValue(
        word: TypeWord,
        end: Int,
    ): Boolean {
        return when {
            word.isConcrete -> word == TypeWord.concrete(word.id, word.isNullable) && word.id < end
            word.isReference -> word == TypeWord.abstract(word.code, word.isNullable) && word.code in TypeWord.EXN..TypeWord.NO_EXN
            else -> word.bits in TypeWord.V128..TypeWord.I32
        }
    }
}
