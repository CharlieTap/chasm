package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import kotlin.random.Random

@InternalChasmApi
class TypeCanonicalizer(private val seed: Int = Random.nextInt()) {

    val types = Types()

    private var slots = IntArray(128) { EMPTY }
    private var hashes = IntArray(64)
    private var recursiveTypes = 0
    private val writer = RecursiveTypeWriter(this)

    val rejection: Rejection?
        get() = writer.rejection

    fun hasRoom(count: Int): Boolean {
        return types.size.toLong() + count <= TypeWord.MAX_ID
    }

    inline fun recursiveType(
        subTypeCount: Int,
        write: RecursiveTypeWriter.() -> Unit,
    ): Int {
        val writer = begin(subTypeCount)
        writer.write()
        return finish(writer)
    }

    fun addAll(other: Types): IntArray {

        require(other !== types)

        val ids = IntArray(other.size)
        var first = 0

        while (first < other.size) {

            val subTypeCount = other.subTypeCounts[first]
            val from = other.starts[first]
            val length = other.starts[first + subTypeCount] - from
            reserve(subTypeCount, length)

            for (offset in 0 until length) {
                val word = TypeWord(other.words[from + offset])
                types.words[types.end + offset] = instantiate(word, first, ids).bits
            }
            for (index in 1..subTypeCount) {
                types.starts[types.size + index] = types.end + other.starts[first + index] - from
            }

            val id = canonicalize(subTypeCount, types.end + length)
            for (index in 0 until subTypeCount) {
                ids[first + index] = id + index
            }

            first += subTypeCount
        }

        return ids
    }

    private fun instantiate(
        word: TypeWord,
        first: Int,
        ids: IntArray,
    ): TypeWord {
        return when {
            !word.isConcrete -> word
            word.id >= first -> word.withId(types.size + word.id - first)
            else -> word.withId(ids[word.id])
        }
    }

    @PublishedApi
    internal fun begin(subTypeCount: Int): RecursiveTypeWriter {
        types.starts[types.size] = types.end
        writer.reset(subTypeCount)
        return writer
    }

    @PublishedApi
    internal fun finish(writer: RecursiveTypeWriter): Int {

        if (writer.subTypeCount == 0 || writer.rejection != null) {
            return Types.NO_TYPE
        }

        return canonicalize(writer.subTypeCount, writer.cursor)
    }

    private fun canonicalize(
        subTypeCount: Int,
        newEnd: Int,
    ): Int {

        val first = types.size
        val hash = hash(first, subTypeCount, types.end, newEnd)
        var slot = hash and (slots.size - 1)

        while (slots[slot] != EMPTY) {
            val candidate = slots[slot]
            if (hashes[candidate] == hash && equal(candidate, subTypeCount, newEnd)) {
                return candidate
            }
            slot = (slot + 1) and (slots.size - 1)
        }

        reserve(subTypeCount, 0)
        for (id in first until first + subTypeCount) {
            types.recursiveTypeIndexes[id] = id - first
            types.subTypeCounts[id] = subTypeCount
            types.appendSuperTypes(id)
        }
        hashes[first] = hash
        slots[slot] = first

        types.size += subTypeCount
        types.end = newEnd
        recursiveTypes++
        if (recursiveTypes * 2 > slots.size) {
            grow()
        }

        return first
    }

    private fun relative(
        word: Int,
        first: Int,
    ): Int {
        val inside = (word and TypeWord.CONCRETE) != 0 && (word and TypeWord.PAYLOAD) >= first
        return if (inside) (word - first) or Int.MIN_VALUE else word
    }

    private fun hash(
        first: Int,
        subTypeCount: Int,
        from: Int,
        to: Int,
    ): Int {

        var hash = seed xor subTypeCount
        for (position in from until to) {
            var mixed = relative(types.words[position], first) * 0xCC9E2D51.toInt()
            mixed = mixed.rotateLeft(15) * 0x1B873593
            hash = (hash xor mixed).rotateLeft(13) * 5 + 0xE6546B64.toInt()
        }

        hash = hash xor (to - from)
        hash = (hash xor (hash ushr 16)) * 0x85EBCA6B.toInt()
        hash = (hash xor (hash ushr 13)) * 0xC2B2AE35.toInt()
        return hash xor (hash ushr 16)
    }

    private fun equal(
        candidate: Int,
        subTypeCount: Int,
        newEnd: Int,
    ): Boolean {

        val from = types.starts[candidate]
        val length = newEnd - types.end
        val sameShape = types.subTypeCounts[candidate] == subTypeCount &&
            types.starts[candidate + subTypeCount] - from == length
        if (!sameShape) {
            return false
        }

        for (index in 1 until subTypeCount) {
            if (types.starts[candidate + index] - from != types.starts[types.size + index] - types.end) {
                return false
            }
        }
        for (offset in 0 until length) {
            val existing = relative(types.words[from + offset], candidate)
            val incoming = relative(types.words[types.end + offset], types.size)
            if (existing != incoming) {
                return false
            }
        }

        return true
    }

    private fun grow() {

        slots = IntArray(slots.size * 2) { EMPTY }

        var first = 0
        while (first < types.size) {
            var slot = hashes[first] and (slots.size - 1)
            while (slots[slot] != EMPTY) {
                slot = (slot + 1) and (slots.size - 1)
            }
            slots[slot] = first
            first += types.subTypeCounts[first]
        }
    }

    internal fun reserve(
        subTypeCount: Int,
        length: Int,
    ) {

        val count = types.size + subTypeCount
        if (count > types.subTypeCounts.size) {
            val capacity = maxOf(count, types.subTypeCounts.size * 2)
            types.recursiveTypeIndexes = types.recursiveTypeIndexes.copyOf(capacity)
            types.subTypeCounts = types.subTypeCounts.copyOf(capacity)
            types.superTypeStarts = types.superTypeStarts.copyOf(capacity + 1)
            hashes = hashes.copyOf(capacity)
        }
        if (count >= types.starts.size) {
            types.starts = types.starts.copyOf(maxOf(count + 1, types.starts.size * 2))
        }
        if (types.end + length > types.words.size) {
            types.words = types.words.copyOf(maxOf(types.end + length, types.words.size * 2))
        }

        types.starts[types.size] = types.end
    }

    private companion object {
        const val EMPTY = -1
    }
}
