package io.github.charlietap.chasm.validator.context.component

import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.table.ImportTypeMatcher
import io.github.charlietap.chasm.type.table.StoreTypes

internal class CoreTypeMatcher(
    private val types: StoreTypes,
    private val importTypeMatcher: ImportTypeMatcher,
) {

    fun function(
        actual: DefinedType,
        expected: DefinedType,
    ): Boolean {
        return importTypeMatcher.function(types.rtt(actual), types.rtt(expected))
    }

    fun table(
        actual: TableType,
        expected: TableType,
    ): Boolean {
        return actual.addressType == expected.addressType &&
            importTypeMatcher.table(types.tableType(actual), types.tableType(expected))
    }

    fun memory(
        actual: MemoryType,
        expected: MemoryType,
    ): Boolean {
        return actual.addressType == expected.addressType && importTypeMatcher.memory(actual, expected)
    }

    fun global(
        actual: GlobalType,
        expected: GlobalType,
    ): Boolean {
        return importTypeMatcher.global(types.word(actual), types.word(expected))
    }

    fun tag(
        actual: TagType,
        expected: TagType,
    ): Boolean {
        return actual.attribute == expected.attribute &&
            types.table.matchesComposite(types.rtt(actual.type).value, types.rtt(expected.type).value)
    }
}
