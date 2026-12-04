package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.type.DefinedType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DefinedTypeIndicesTest {

    @Test
    fun `a type in the list is found by identity when its type index is -1`() {

        val first = DefinedType(functionRecursiveType(), 0)
        val second = DefinedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())))), 0)

        val index = DefinedTypeIndices(listOf(first, second)).index(second)

        assertEquals(1, index)
    }

    @Test
    fun `a type outside the list resolves through its type index when the list holds an equal type at that index`() {

        val first = DefinedType(functionRecursiveType(), 0, 0)
        val second = DefinedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())))), 0, 1)

        val index = DefinedTypeIndices(listOf(first, second))
            .index(DefinedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())))), 0, 1))

        assertEquals(1, index)
    }

    @Test
    fun `a type the list does not hold fails with the message of the declaration calls`() {

        val indices = DefinedTypeIndices(listOf(DefinedType(functionRecursiveType(), 0, 0)))

        val exception = assertFailsWith<IllegalArgumentException> {
            indices.index(DefinedType(functionRecursiveType(functionType(params = resultType(listOf(i32ValueType())))), 0, 0))
        }

        assertEquals("a heap type names a type the module does not define", exception.message)
    }
}
