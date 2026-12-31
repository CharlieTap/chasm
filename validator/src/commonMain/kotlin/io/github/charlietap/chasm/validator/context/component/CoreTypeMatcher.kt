package io.github.charlietap.chasm.validator.context.component

import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.table.PublicTypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ext.word

internal class CoreTypeMatcher {

    private val canonicalizer = TypeCanonicalizer()
    private val publicTypes = PublicTypeCanonicalizer(canonicalizer)

    fun function(
        actual: DefinedType,
        expected: DefinedType,
    ): Boolean {
        return canonicalizer.types.isSubType(publicTypes.id(actual), publicTypes.id(expected))
    }

    fun table(
        actual: TableType,
        expected: TableType,
    ): Boolean {
        return actual.addressType == expected.addressType &&
            publicTypes.word(actual.referenceType) == publicTypes.word(expected.referenceType) &&
            limits(actual.limits, expected.limits)
    }

    fun memory(
        actual: MemoryType,
        expected: MemoryType,
    ): Boolean {
        return actual.addressType == expected.addressType &&
            actual.shared == expected.shared &&
            limits(actual.limits, expected.limits)
    }

    fun global(
        actual: GlobalType,
        expected: GlobalType,
    ): Boolean {
        return canonicalizer.types.matchesField(word(actual), word(expected))
    }

    fun tag(
        actual: TagType,
        expected: TagType,
    ): Boolean {
        return actual.attribute == expected.attribute &&
            canonicalizer.types.matchesComposite(publicTypes.id(actual.type), publicTypes.id(expected.type))
    }

    private fun word(type: GlobalType): TypeWord {
        val word = publicTypes.word(type.valueType)
        return if (type.mutability == Mutability.Var) word.mutable() else word
    }

    private fun limits(
        actual: Limits,
        expected: Limits,
    ): Boolean {

        val actualMax = actual.max
        val expectedMax = expected.max

        return actual.min >= expected.min &&
            (expectedMax == null || actualMax != null && actualMax <= expectedMax)
    }
}
