package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TypesReaderTest {

    @Test
    fun `a table that is written and read back holds the same ints`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val _ = canonicalizer.recursiveType(2) {
            subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE)
            put(TypeWord.number(TypeWord.I8).mutable())
            put(TypeWord.concrete(first + 1, nullable = true))
            endSubType()
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            count(1)
            put(TypeWord.concrete(first, nullable = false))
            put(TypeWord.number(TypeWord.V128))
            endSubType()
        }
        val ints = canonicalizer.types.toInts()

        val actual = Types.read(ints)

        assertContentEquals(ints, actual?.toInts())
    }

    @Test
    fun `a table that is read back answers sub type questions`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        repeat(3) { index ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType = index - 1)
                endSubType()
            }
        }

        val types = assertNotNull(Types.read(canonicalizer.types.toInts()))

        assertEquals(true to false, types.isSubType(2, 0) to types.isSubType(0, 2))
    }

    @Test
    fun `an empty table can be read`() {
        assertEquals(0, Types.read(intArrayOf(0, 0, 0))?.size)
    }

    @Test
    fun `a header that does not fit the array is refused`() {

        val arrays = listOf(
            intArrayOf(),
            intArrayOf(0, 0),
            intArrayOf(-1, 0, 0),
            intArrayOf(0, -1, 0),
            intArrayOf(1, 2, 1, 0, 2, 1),
            intArrayOf(1, 2, 1, 0, 2, 1, 0, 0),
            intArrayOf(Int.MAX_VALUE, 0, 0),
            intArrayOf(0, Int.MAX_VALUE, 0),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `rows that do not tile the words are refused`() {

        val arrays = listOf(
            intArrayOf(1, 2, 1, 1, 2, 1, 0),
            intArrayOf(1, 3, 1, 0, 2, 1, 0, 0x7F),
            intArrayOf(1, 1, 1, 0, 1, 1),
            intArrayOf(2, 4, 1, 1, 0, 6, 4, 1, 0, 1, 0),
            intArrayOf(2, 4, 1, 1, 0, -2, 4, 1, 0, 1, 0),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `recursive types that do not tile the table are refused`() {

        val arrays = listOf(
            intArrayOf(1, 2, 0, 0, 2, 1, 0),
            intArrayOf(1, 2, 2, 0, 2, 1, 0),
            intArrayOf(1, 2, -1, 0, 2, 1, 0),
            intArrayOf(2, 4, 2, 1, 0, 2, 4, 1, 0, 1, 0),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `an unknown composite kind or flag is refused`() {

        val arrays = listOf(
            intArrayOf(1, 2, 1, 0, 2, 3, 0),
            intArrayOf(1, 2, 1, 0, 2, 8 + 1, 0),
            intArrayOf(1, 2, 1, 0, 2, Int.MIN_VALUE + 1, 0),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `a super type that is not an earlier concrete type is refused`() {

        val superTypes = listOf(
            TypeWord.concrete(0, nullable = false),
            TypeWord.concrete(1, nullable = false),
            TypeWord.abstract(TypeWord.ANY, nullable = false),
            TypeWord.number(TypeWord.I32),
        )

        val actual = superTypes.mapNotNull { superType -> Types.read(intArrayOf(1, 2, 1, 0, 2, 1, superType.bits)) }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `a nullable or mutable super type is refused`() {

        val superTypes = listOf(
            TypeWord.concrete(0, nullable = true),
            TypeWord.concrete(0, nullable = false).mutable(),
        )

        val actual = superTypes.mapNotNull { superType -> Types.read(intArrayOf(2, 4, 1, 1, 0, 2, 4, 1, 0, 1, superType.bits)) }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `a chain of super types that is too deep is refused`() {

        val size = MAX_SUB_TYPE_DEPTH + 2
        val counts = IntArray(size) { 1 }
        val starts = IntArray(size + 1) { id -> id * 2 }
        val words = IntArray(size * 2) { position ->
            when {
                position % 2 == 0 -> CompositeKind.Struct.ordinal
                position == 1 -> TypeWord.Absent.bits
                else -> TypeWord.concrete(position / 2 - 1, nullable = false).bits
            }
        }

        assertNull(Types.read(intArrayOf(size, size * 2) + counts + starts + words))
    }

    @Test
    fun `a function without a valid parameter count is refused`() {

        val arrays = listOf(
            intArrayOf(1, 2, 1, 0, 2, 0, 0),
            intArrayOf(1, 3, 1, 0, 3, 0, 0, 1),
            intArrayOf(1, 3, 1, 0, 3, 0, 0, -1),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `an array without exactly one field is refused`() {

        val arrays = listOf(
            intArrayOf(1, 2, 1, 0, 2, 2, 0),
            intArrayOf(1, 4, 1, 0, 4, 2, 0, 0x7F, 0x7F),
        )

        assertEquals(emptyList(), arrays.mapNotNull(Types::read))
    }

    @Test
    fun `a field that is not a known type is refused`() {

        val fields = listOf(
            0,
            TypeWord.BOTTOM,
            0x79,
            0x80,
            -1,
            TypeWord.NULLABLE or TypeWord.I32,
            TypeWord.CONCRETE,
            TypeWord.abstract(TypeWord.BOTTOM, nullable = true).bits,
            TypeWord.abstract(TypeWord.I32, nullable = true).bits,
            TypeWord.concrete(1, nullable = true).bits,
            TypeWord.concrete(TypeWord.UNKNOWN_ID, nullable = true).bits,
        )

        val actual = fields.filter { field -> Types.read(intArrayOf(1, 3, 1, 0, 3, 1, 0, field)) != null }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `a packed or mutable parameter is refused`() {

        val parameters = listOf(
            TypeWord.number(TypeWord.I8),
            TypeWord.number(TypeWord.I16),
            TypeWord.number(TypeWord.I32).mutable(),
        )

        val actual = parameters.mapNotNull { parameter -> Types.read(intArrayOf(1, 4, 1, 0, 4, 0, 0, 1, parameter.bits)) }

        assertEquals(emptyList(), actual)
    }
}
