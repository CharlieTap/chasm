package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TypeCanonicalizerTest {

    @Test
    fun `equal recursive types get the same id`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val ids = List(2) {
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.number(TypeWord.I32))
                endSubType()
            }
        }

        assertEquals(listOf(0, 0), ids)
    }

    @Test
    fun `an equal recursive type adds nothing to the table`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        repeat(2) {
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Array, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.number(TypeWord.I8))
                endSubType()
            }
        }

        assertEquals(1, canonicalizer.types.size)
    }

    @Test
    fun `one difference in a struct makes a different type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val i32 = TypeWord.number(TypeWord.I32)
        val any = TypeWord.abstract(TypeWord.ANY, nullable = true)
        val variants = listOf(
            true to listOf(i32, any),
            false to listOf(i32, any),
            true to listOf(any, i32),
            true to listOf(i32.mutable(), any),
            true to listOf(i32, TypeWord.abstract(TypeWord.ANY, nullable = false)),
            true to listOf(i32),
        )

        val ids = variants.map { (final, fields) ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final, Types.NO_SUPER_TYPE)
                fields.forEach { field -> put(field) }
                endSubType()
            }
        }

        assertEquals(variants.indices.toList(), ids)
    }

    @Test
    fun `moving a type between parameters and results makes a different type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val ids = listOf(1, 0).map { parameterCount ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
                count(parameterCount)
                put(TypeWord.number(TypeWord.I32))
                endSubType()
            }
        }

        assertEquals(listOf(0, 1), ids)
    }

    @Test
    fun `the order of sub types matters`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val kinds = listOf(CompositeKind.Struct, CompositeKind.Function)

        val ids = listOf(kinds, kinds.reversed()).map { order ->
            canonicalizer.recursiveType(2) {
                order.forEach { kind ->
                    subType(kind, final = true, superType = Types.NO_SUPER_TYPE)
                    if (kind == CompositeKind.Function) {
                        count(0)
                    }
                    endSubType()
                }
            }
        }

        assertEquals(listOf(0, 2), ids)
    }

    @Test
    fun `recursive types that refer to themselves in the same way are equal`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            endSubType()
        }

        val ids = List(2) {
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.concrete(first, nullable = true))
                endSubType()
            }
        }

        assertEquals(listOf(1, 1), ids)
    }

    @Test
    fun `a reference to itself differs from a reference to an equal earlier type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val itself = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            put(TypeWord.concrete(first, nullable = true))
            endSubType()
        }

        val outside = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            put(TypeWord.concrete(itself, nullable = true))
            endSubType()
        }

        assertNotEquals(itself, outside)
    }

    @Test
    fun `references to different earlier types make different types`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val earlier = listOf(TypeWord.I32, TypeWord.I64).map { code ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Array, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.number(code))
                endSubType()
            }
        }

        val ids = earlier.map { id ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Array, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.concrete(id, nullable = true))
                endSubType()
            }
        }

        assertEquals(listOf(2, 3), ids)
    }

    @Test
    fun `an empty recursive type canonicalizes nothing`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val id = canonicalizer.recursiveType(0) {}

        assertEquals(Types.NO_TYPE to 0, id to canonicalizer.types.size)
    }

    @Test
    fun `an unknown word rejects the recursive type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            put(TypeWord.concrete(TypeWord.UNKNOWN_ID, nullable = true))
            endSubType()
        }

        assertEquals(Types.NO_TYPE to Rejection.UnknownType, id to canonicalizer.rejection)
    }

    @Test
    fun `an unknown super type rejects the recursive type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = TypeWord.UNKNOWN_ID)
            endSubType()
        }

        assertEquals(Types.NO_TYPE to Rejection.UnknownType, id to canonicalizer.rejection)
    }

    @Test
    fun `a type that is its own super type rejects the recursive type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = false, superType = first)
            endSubType()
        }

        assertEquals(Types.NO_TYPE to Rejection.SuperTypeNotEarlier, id to canonicalizer.rejection)
    }

    @Test
    fun `a rejected recursive type leaves the table as it was`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val _ = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = false, superType = first)
            endSubType()
        }

        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE)
            endSubType()
        }

        assertEquals(0 to null, id to canonicalizer.rejection)
    }

    @Test
    fun `the deepest chain of super types is accepted and one more is rejected`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val ids = List(MAX_SUB_TYPE_DEPTH + 2) { depth ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType = depth - 1)
                endSubType()
            }
        }

        val expected = List(MAX_SUB_TYPE_DEPTH + 1) { depth -> depth } + Types.NO_TYPE
        assertEquals(expected to Rejection.SuperTypeTooDeep, ids to canonicalizer.rejection)
    }

    @Test
    fun `depth is counted inside one recursive type`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val subTypeCount = MAX_SUB_TYPE_DEPTH + 2

        val _ = canonicalizer.recursiveType(subTypeCount) {
            repeat(subTypeCount) { index ->
                subType(CompositeKind.Struct, final = false, superType = if (index == 0) Types.NO_SUPER_TYPE else first + index - 1)
                endSubType()
            }
        }

        assertEquals(Rejection.SuperTypeTooDeep, canonicalizer.rejection)
    }

    @Test
    fun `there is room for ids up to the largest one`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        assertEquals(true to false, canonicalizer.hasRoom(TypeWord.MAX_ID) to canonicalizer.hasRoom(TypeWord.MAX_ID + 1))
    }

    @Test
    fun `adding a table to an empty one keeps its ids`() {

        val source = TypeCanonicalizer(seed = 0)
        repeat(300) { index ->
            val _ = source.recursiveType(1) {
                subType(CompositeKind.Struct, final = true, superType = index - 1 - index % 3)
                repeat(index) { put(TypeWord.concrete(first, nullable = true)) }
                endSubType()
            }
        }

        val ids = TypeCanonicalizer(seed = 1).addAll(source.types)

        assertContentEquals(IntArray(source.types.size) { id -> id }, ids)
    }

    @Test
    fun `adding a table twice adds nothing the second time`() {

        val source = TypeCanonicalizer(seed = 0)
        repeat(2) { parameterCount ->
            val _ = source.recursiveType(1) {
                subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
                count(parameterCount)
                repeat(parameterCount) { put(TypeWord.concrete(first - 1, nullable = true)) }
                endSubType()
            }
        }
        val canonicalizer = TypeCanonicalizer(seed = 1)
        val first = canonicalizer.addAll(source.types)

        val second = canonicalizer.addAll(source.types)

        assertEquals(first.toList() to 2, second.toList() to canonicalizer.types.size)
    }

    @Test
    fun `tables with the same types in another order share ids`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)

        val ids = listOf(listOf(TypeWord.I32, TypeWord.I64), listOf(TypeWord.I64, TypeWord.I32)).map { codes ->
            val source = TypeCanonicalizer(seed = 1)
            codes.forEach { code ->
                val _ = source.recursiveType(1) {
                    subType(CompositeKind.Array, final = true, superType = Types.NO_SUPER_TYPE)
                    put(TypeWord.number(code))
                    endSubType()
                }
            }
            canonicalizer.addAll(source.types).toList()
        }

        assertEquals(listOf(listOf(0, 1), listOf(1, 0)), ids)
    }

    @Test
    fun `ids do not depend on the seed`() {

        val ids = List(2) { seed ->
            val canonicalizer = TypeCanonicalizer(seed)
            List(400) { index ->
                canonicalizer.recursiveType(1) {
                    subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
                    repeat(index % 150) { put(TypeWord.number(TypeWord.I32)) }
                    endSubType()
                }
            }
        }

        assertEquals(ids[0], ids[1])
    }

    @Test
    fun `isSubType follows the chain of super types`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        repeat(3) { index ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType = index - 1)
                endSubType()
            }
        }

        val types = canonicalizer.types

        assertTrue(types.isSubType(2, 0) && types.isSubType(2, 1) && types.isSubType(2, 2))
    }

    @Test
    fun `isSubType is false for a super type and for a sibling`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        listOf(Types.NO_SUPER_TYPE, 0, 0).forEachIndexed { index, superType ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType)
                repeat(index) { put(TypeWord.number(TypeWord.I32)) }
                endSubType()
            }
        }

        val types = canonicalizer.types

        assertFalse(types.isSubType(0, 1) || types.isSubType(1, 2) || types.isSubType(2, 1))
    }
}
