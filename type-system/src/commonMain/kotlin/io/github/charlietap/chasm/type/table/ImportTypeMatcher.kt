package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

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
        actual: TypeWord,
        expected: TypeWord,
    ): Boolean {
        return actual == expected
    }
}
