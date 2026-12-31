package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypeWordTest {

    @Test
    fun `i8 and i16 are packed whether or not they are mutable`() {

        val words = listOf(TypeWord.number(TypeWord.I8), TypeWord.number(TypeWord.I16))

        val actual = words.all { word -> word.isPacked && word.mutable().isPacked }

        assertTrue(actual)
    }

    @Test
    fun `a concrete reference whose id equals a packed code is not packed`() {

        val ids = listOf(TypeWord.I8, TypeWord.I16)

        val actual = ids.any { id ->
            TypeWord.concrete(id, nullable = true).isPacked || TypeWord.concrete(id, nullable = false).isPacked
        }

        assertFalse(actual)
    }

    @Test
    fun `a concrete reference has the same kind whatever its id`() {

        val ids = TypeWord.BOTTOM..TypeWord.I32

        val actual = ids.map { id -> TypeWord.concrete(id, nullable = false).kind }.distinct()

        assertEquals(listOf(WordKind.ConcreteReference), actual)
    }

    @Test
    fun `every other word has the kind of its code`() {

        val words = listOf(
            TypeWord.Bottom,
            TypeWord.number(TypeWord.I32),
            TypeWord.number(TypeWord.F64),
            TypeWord.number(TypeWord.V128),
            TypeWord.number(TypeWord.I8),
            TypeWord.abstract(TypeWord.ANY, nullable = true),
            TypeWord.abstract(TypeWord.BOTTOM, nullable = false),
        )

        val actual = words.map { word -> word.kind }

        val expected = listOf(
            WordKind.Bottom,
            WordKind.Number,
            WordKind.Number,
            WordKind.Vector,
            WordKind.Packed,
            WordKind.AbstractReference,
            WordKind.AbstractReference,
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `a packed field unpacks to i32`() {

        val field = TypeWord.number(TypeWord.I16).mutable()

        assertEquals(TypeWord.number(TypeWord.I32), field.unpacked)
    }

    @Test
    fun `unpacking a concrete reference only drops its mutability`() {

        val reference = TypeWord.concrete(TypeWord.I8, nullable = true)

        assertEquals(reference, reference.mutable().unpacked)
    }

    @Test
    fun `replacing an id keeps the flags`() {

        val field = TypeWord.concrete(3, nullable = true).mutable()

        assertEquals(TypeWord.concrete(9, nullable = true).mutable(), field.withId(9))
    }

    @Test
    fun `a nullable reference made non null keeps everything else`() {

        val actual = TypeWord.concrete(3, nullable = true).mutable().nonNull()

        assertEquals(TypeWord.concrete(3, nullable = false).mutable(), actual)
    }

    @Test
    fun `only a concrete reference to the reserved id is unknown`() {

        val words = listOf(
            TypeWord.concrete(TypeWord.UNKNOWN_ID, nullable = true),
            TypeWord.concrete(TypeWord.MAX_ID, nullable = true),
            TypeWord.abstract(TypeWord.ANY, nullable = true),
        )

        assertEquals(listOf(true, false, false), words.map { word -> word.isUnknown })
    }
}
