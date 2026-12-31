package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.abstractHeapType
import io.github.charlietap.chasm.fixture.type.concreteDefinedTypeHeapType
import io.github.charlietap.chasm.fixture.type.concreteRecursiveTypeIndexHeapType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.type.DefinedType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PublicTypeCanonicalizerTest {

    @Test
    fun `equal values get the same id`() {

        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))

        val ids = List(2) { canonicalizer.id(DefinedType(recursiveType(listOf(openSubType(), finalSubType())), 1)) }

        assertEquals(listOf(1, 1), ids)
    }

    @Test
    fun `a reference to a defined type adds that type first`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val struct = DefinedType(recursiveType(listOf(finalSubType(compositeType = structCompositeType()))), 0)

        val word = PublicTypeCanonicalizer(canonicalizer).word(referenceValueType(refNullReferenceType(concreteDefinedTypeHeapType(struct))))

        assertEquals(TypeWord.concrete(0, nullable = true) to CompositeKind.Struct, word to canonicalizer.types.compositeKind(0))
    }

    @Test
    fun `a recursive type index outside a recursive type is refused`() {

        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))

        val _ = assertFailsWith<IllegalArgumentException> {
            canonicalizer.word(refNullReferenceType(concreteRecursiveTypeIndexHeapType(0)))
        }
    }

    @Test
    fun `a recursive type index past the end of its recursive type is refused`() {

        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))
        val type = DefinedType(recursiveType(listOf(openSubType(listOf(concreteRecursiveTypeIndexHeapType(1))))), 0)

        val _ = assertFailsWith<IllegalArgumentException> { canonicalizer.id(type) }
    }

    @Test
    fun `an abstract super type is refused`() {

        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))
        val type = DefinedType(recursiveType(listOf(openSubType(listOf(abstractHeapType())))), 0)

        val _ = assertFailsWith<IllegalArgumentException> { canonicalizer.id(type) }
    }

    @Test
    fun `a defined type outside its recursive type is refused`() {

        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))

        val _ = assertFailsWith<IllegalArgumentException> { canonicalizer.id(DefinedType(recursiveType(), 1)) }
    }
}
