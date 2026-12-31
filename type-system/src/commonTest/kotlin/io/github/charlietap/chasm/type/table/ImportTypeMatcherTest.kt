package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.concreteDefinedTypeHeapType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.type.DefinedType
import kotlin.test.Test
import kotlin.test.assertEquals

class ImportTypeMatcherTest {

    @Test
    fun `a function of a sub type matches`() {

        val storeTypes = StoreTypes()
        val superType = DefinedType(recursiveType(listOf(openSubType())), 0)
        val sup = storeTypes.rtt(superType)
        val sub = storeTypes.rtt(DefinedType(recursiveType(listOf(finalSubType(listOf(concreteDefinedTypeHeapType(superType))))), 0))
        val matcher = ImportTypeMatcher(storeTypes)

        assertEquals(true to false, matcher.function(sub, sup) to matcher.function(sup, sub))
    }

    @Test
    fun `a tag of a sub type does not match`() {

        val storeTypes = StoreTypes()
        val superType = DefinedType(recursiveType(listOf(openSubType())), 0)
        val sup = storeTypes.rtt(superType)
        val sub = storeTypes.rtt(DefinedType(recursiveType(listOf(finalSubType(listOf(concreteDefinedTypeHeapType(superType))))), 0))
        val matcher = ImportTypeMatcher(storeTypes)

        assertEquals(true to false, matcher.tag(sup, sup) to matcher.tag(sub, sup))
    }

    @Test
    fun `tags with the same parameters and different defined types do not match`() {

        val storeTypes = StoreTypes()
        val open = storeTypes.rtt(DefinedType(recursiveType(listOf(openSubType())), 0))
        val final = storeTypes.rtt(DefinedType(recursiveType(listOf(finalSubType())), 0))

        assertEquals(false, ImportTypeMatcher(storeTypes).tag(open, final))
    }

    @Test
    fun `an immutable global accepts a sub type and a mutable one does not`() {

        val matcher = ImportTypeMatcher(StoreTypes())
        val none = TypeWord.abstract(TypeWord.NONE, nullable = true)
        val any = TypeWord.abstract(TypeWord.ANY, nullable = true)

        assertEquals(true to false, matcher.global(none, any) to matcher.global(none.mutable(), any.mutable()))
    }

    @Test
    fun `a table needs the same type`() {

        val matcher = ImportTypeMatcher(StoreTypes())
        val none = TypeWord.abstract(TypeWord.NONE, nullable = true)
        val any = TypeWord.abstract(TypeWord.ANY, nullable = true)

        assertEquals(true to false, matcher.table(any, any) to matcher.table(none, any))
    }
}
