package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.MemoryType

@InternalChasmApi
class ImportTypeMatcher(private val types: StoreTypes) {

    fun function(
        actual: RTT,
        expected: RTT,
    ): Boolean {
        return types.isSubType(actual, expected)
    }

    fun tag(
        actual: RTT,
        expected: RTT,
    ): Boolean {
        return actual == expected
    }

    fun global(
        actual: TypeWord,
        expected: TypeWord,
    ): Boolean {
        return types.table.matchesField(actual, expected)
    }

    fun table(
        actual: CanonicalTableType,
        expected: CanonicalTableType,
    ): Boolean {
        return actual.referenceType == expected.referenceType && limits(actual.limits, expected.limits)
    }

    fun memory(
        actual: MemoryType,
        expected: MemoryType,
    ): Boolean {
        return actual.shared == expected.shared && limits(actual.limits, expected.limits)
    }

    private fun limits(
        actual: Limits,
        expected: Limits,
    ): Boolean {

        val actualMaximum = actual.max
        val expectedMaximum = expected.max
        val withinMaximum = expectedMaximum == null || actualMaximum != null && actualMaximum <= expectedMaximum

        return actual.min >= expected.min && withinMaximum
    }
}
