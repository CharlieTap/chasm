package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.table.typesInts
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
            subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE) {
                type(TypeWord.I8.mutable())
                type(TypeWord.concrete(firstId + 1, nullable = true))
            }
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                parameterCount(1)
                type(TypeWord.concrete(firstId, nullable = false))
                type(TypeWord.V128)
            }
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
                subType(CompositeKind.Struct, final = false, superType = index - 1) {}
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

        val tables = mapOf(
            "no ints" to intArrayOf(),
            "no starts" to intArrayOf(0, 0),
            "a negative size" to typesInts(size = -1),
            "a negative end" to typesInts(end = -1),
            "fewer words than the end" to typesInts(words = intArrayOf(1), end = 2),
            "more words than the end" to typesInts(words = intArrayOf(1, 0, 0), end = 2),
            "the largest size" to typesInts(size = Int.MAX_VALUE),
            "the largest end" to typesInts(end = Int.MAX_VALUE),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `rows that do not tile the words are refused`() {

        val tables = mapOf(
            "a first row that starts late" to typesInts(starts = intArrayOf(1, 2)),
            "a last row that ends early" to typesInts(words = intArrayOf(1, 0, 0x7F)),
            "a row without a super type" to typesInts(starts = intArrayOf(0, 1), words = intArrayOf(1)),
            "a row that starts past the end" to typesInts(intArrayOf(1, 1), intArrayOf(0, 6, 4), intArrayOf(1, 0, 1, 0)),
            "a row that starts before the words" to typesInts(intArrayOf(1, 1), intArrayOf(0, -2, 4), intArrayOf(1, 0, 1, 0)),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `recursive types that do not tile the table are refused`() {

        val tables = mapOf(
            "no sub types" to typesInts(subTypeCounts = intArrayOf(0)),
            "more sub types than rows" to typesInts(subTypeCounts = intArrayOf(2)),
            "a negative count" to typesInts(subTypeCounts = intArrayOf(-1)),
            "a second sub type with another count" to typesInts(intArrayOf(2, 1), intArrayOf(0, 2, 4), intArrayOf(1, 0, 1, 0)),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `an unknown composite kind or flag is refused`() {

        val tables = mapOf(
            "an unknown kind" to typesInts(words = intArrayOf(3, 0)),
            "an unknown flag" to typesInts(words = intArrayOf(8 + 1, 0)),
            "the sign bit" to typesInts(words = intArrayOf(Int.MIN_VALUE + 1, 0)),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `a super type that is not an earlier concrete type is refused`() {

        val superTypes = listOf(
            TypeWord.concrete(0, nullable = false),
            TypeWord.concrete(1, nullable = false),
            TypeWord.abstract(TypeCode.ANY, nullable = false),
            TypeWord.I32,
        )

        val actual = superTypes.mapNotNull { superType -> Types.read(typesInts(words = intArrayOf(1, superType.bits))) }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `a nullable or mutable super type is refused`() {

        val superTypes = listOf(
            TypeWord.concrete(0, nullable = true),
            TypeWord.concrete(0, nullable = false).mutable(),
        )

        val actual = superTypes.mapNotNull { superType ->
            Types.read(typesInts(intArrayOf(1, 1), intArrayOf(0, 2, 4), intArrayOf(1, 0, 1, superType.bits)))
        }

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

        assertNull(Types.read(typesInts(counts, starts, words)))
    }

    @Test
    fun `a function without a valid parameter count is refused`() {

        val tables = mapOf(
            "no count" to typesInts(words = intArrayOf(0, 0)),
            "more parameters than types" to typesInts(starts = intArrayOf(0, 3), words = intArrayOf(0, 0, 1)),
            "a negative count" to typesInts(starts = intArrayOf(0, 3), words = intArrayOf(0, 0, -1)),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `an array without exactly one field is refused`() {

        val tables = mapOf(
            "no field" to typesInts(words = intArrayOf(2, 0)),
            "two fields" to typesInts(starts = intArrayOf(0, 4), words = intArrayOf(2, 0, 0x7F, 0x7F)),
        )

        val actual = tables.filterValues { ints -> Types.read(ints) != null }.keys

        assertEquals(emptySet(), actual)
    }

    @Test
    fun `a field that is not a known type is refused`() {

        val fields = listOf(
            0,
            TypeCode.BOTTOM,
            0x79,
            0x80,
            -1,
            TypeWord.NULLABLE or TypeCode.I32,
            TypeWord.CONCRETE,
            TypeWord.abstract(TypeCode.BOTTOM, nullable = true).bits,
            TypeWord.abstract(TypeCode.I32, nullable = true).bits,
            TypeWord.concrete(1, nullable = true).bits,
            TypeWord.concrete(TypeWord.UNKNOWN_ID, nullable = true).bits,
        )

        val actual = fields.filter { field ->
            Types.read(typesInts(starts = intArrayOf(0, 3), words = intArrayOf(1, 0, field))) != null
        }

        assertEquals(emptyList(), actual)
    }

    @Test
    fun `a packed or mutable parameter is refused`() {

        val parameters = listOf(
            TypeWord.I8,
            TypeWord.I16,
            TypeWord.I32.mutable(),
        )

        val actual = parameters.mapNotNull { parameter ->
            Types.read(typesInts(starts = intArrayOf(0, 4), words = intArrayOf(0, 0, 1, parameter.bits)))
        }

        assertEquals(emptyList(), actual)
    }
}
