package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import kotlin.test.Test
import kotlin.test.assertEquals

class InstanceTypesTest {

    @Test
    fun `instantiating a concrete reference gives it the runtime type`() {

        val moduleTypes = moduleTypes(listOf(recursiveType(listOf(openSubType())), recursiveType(listOf(finalSubType()))))
        val instanceTypes = InstanceTypes(moduleTypes, intArrayOf(7, 9))

        assertEquals(TypeWord.concrete(9, nullable = true), instanceTypes.instantiate(TypeWord.concrete(1, nullable = true)))
    }

    @Test
    fun `instantiating any other word leaves it alone`() {

        val instanceTypes = InstanceTypes(moduleTypes(), intArrayOf())
        val words = listOf(TypeWord.number(TypeWord.I32), TypeWord.abstract(TypeWord.ANY, nullable = true))

        assertEquals(words, words.map { word -> instanceTypes.instantiate(word) })
    }
}
