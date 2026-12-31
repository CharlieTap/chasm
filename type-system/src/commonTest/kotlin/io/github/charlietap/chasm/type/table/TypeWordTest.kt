package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypeWordTest {

    @Test
    fun `i8 and i16 are packed whether or not they are mutable`() {

        val words = listOf(TypeWord.I8, TypeWord.I16)

        val actual = words.all { word -> word.isPacked && word.mutable().isPacked }

        assertTrue(actual)
    }

    @Test
    fun `a concrete reference whose id equals a packed code is not packed`() {

        val ids = listOf(TypeCode.I8, TypeCode.I16)

        val actual = ids.any { id ->
            TypeWord.concrete(id, nullable = true).isPacked || TypeWord.concrete(id, nullable = false).isPacked
        }

        assertFalse(actual)
    }

    @Test
    fun `a concrete reference is never a number whatever its id`() {

        val ids = TypeCode.BOTTOM..TypeCode.I32

        val actual = ids.filter { id -> TypeWord.concrete(id, nullable = false).isNumber }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `only i32 i64 f32 and f64 are numbers`() {

        val words = listOf(
            TypeWord.Bottom,
            TypeWord.I32,
            TypeWord.I64,
            TypeWord.F32,
            TypeWord.F64,
            TypeWord.V128,
            TypeWord.I8,
            TypeWord.I16,
            TypeWord.abstract(TypeCode.ANY, nullable = true),
        )

        val actual = words.filter { word -> word.isNumber }

        assertEquals(listOf(TypeWord.I32, TypeWord.I64, TypeWord.F32, TypeWord.F64), actual)
    }

    @Test
    fun `a packed field unpacks to i32`() {

        val field = TypeWord.I16.mutable()

        assertEquals(TypeWord.I32, field.unpacked)
    }

    @Test
    fun `unpacking a concrete reference only drops its mutability`() {

        val reference = TypeWord.concrete(TypeCode.I8, nullable = true)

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
            TypeWord.abstract(TypeCode.ANY, nullable = true),
        )

        assertEquals(listOf(true, false, false), words.map { word -> word.isUnknown })
    }
}
