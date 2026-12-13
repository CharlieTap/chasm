package io.github.charlietap.chasm.embedding.shapes

import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.type.ValueType

class UnboxedCall internal constructor(
    private val engine: Engine,
    private val call: Any,
    parameters: List<ValueType>,
    results: List<ValueType>,
) {

    private val words = LongArray(maxOf(parameters.size, results.size))

    private val referenceSlots = words.indices.filter { index ->
        parameters.getOrNull(index) is ValueType.Reference || results.getOrNull(index) is ValueType.Reference
    }.toIntArray()

    private val argumentOnlySlots = words.indices.filter { index ->
        parameters.getOrNull(index) is ValueType.Reference && results.getOrNull(index) !is ValueType.Reference
    }.toIntArray()

    private val references = arrayOfNulls<Any>(if (referenceSlots.isEmpty()) 0 else words.size)

    fun writeI32(
        index: Int,
        value: Int,
    ) {
        words[index] = value.toLong()
    }

    fun writeI64(
        index: Int,
        value: Long,
    ) {
        words[index] = value
    }

    fun writeF32(
        index: Int,
        value: Float,
    ) {
        words[index] = value.toRawBits().toLong()
    }

    fun writeF64(
        index: Int,
        value: Double,
    ) {
        words[index] = value.toRawBits()
    }

    fun writeReference(
        index: Int,
        value: Any?,
    ) {
        references[index] = value
    }

    operator fun invoke(): ChasmResult<Unit, InvocationError> {

        var slotsToClear = referenceSlots
        try {

            val outcome = engine.invoke(call, words, references)
            if (outcome is ChasmResult.Success) {
                slotsToClear = argumentOnlySlots
            }

            return outcome
        } finally {
            for (slot in slotsToClear) {
                references[slot] = null
            }
        }
    }

    fun readI32(index: Int): Int {
        return words[index].toInt()
    }

    fun readI64(index: Int): Long {
        return words[index]
    }

    fun readF32(index: Int): Float {
        return Float.fromBits(words[index].toInt())
    }

    fun readF64(index: Int): Double {
        return Double.fromBits(words[index])
    }

    fun takeReference(index: Int): Any? {

        val value = references[index]
        references[index] = null

        return value
    }
}
