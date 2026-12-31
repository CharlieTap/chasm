package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypesTest {

    @Test
    fun `abstract heap types match the way the spec orders them`() {

        val superTypes = mapOf(
            TypeCode.ANY to listOf(TypeCode.ANY),
            TypeCode.EQ to listOf(TypeCode.EQ, TypeCode.ANY),
            TypeCode.I31 to listOf(TypeCode.I31, TypeCode.EQ, TypeCode.ANY),
            TypeCode.STRUCT to listOf(TypeCode.STRUCT, TypeCode.EQ, TypeCode.ANY),
            TypeCode.ARRAY to listOf(TypeCode.ARRAY, TypeCode.EQ, TypeCode.ANY),
            TypeCode.NONE to listOf(TypeCode.NONE, TypeCode.I31, TypeCode.STRUCT, TypeCode.ARRAY, TypeCode.EQ, TypeCode.ANY),
            TypeCode.FUNC to listOf(TypeCode.FUNC),
            TypeCode.NO_FUNC to listOf(TypeCode.NO_FUNC, TypeCode.FUNC),
            TypeCode.EXTERN to listOf(TypeCode.EXTERN),
            TypeCode.NO_EXTERN to listOf(TypeCode.NO_EXTERN, TypeCode.EXTERN),
            TypeCode.EXN to listOf(TypeCode.EXN),
            TypeCode.NO_EXN to listOf(TypeCode.NO_EXN, TypeCode.EXN),
        )

        val actual = superTypes.keys.associateWith { sub ->
            superTypes.keys.filter { sup -> Types.abstractMatches(sub, sup) }.toSet()
        }

        assertEquals(superTypes.mapValues { entry -> entry.value.toSet() }, actual)
    }

    @Test
    fun `bottom matches every type`() {

        val types = Types()
        val words = listOf(
            TypeWord.I32,
            TypeWord.V128,
            TypeWord.abstract(TypeCode.EXTERN, nullable = false),
            TypeWord.concrete(0, nullable = false),
        )

        assertTrue(words.all { word -> types.matches(TypeWord.Bottom, word) })
    }

    @Test
    fun `a nullable reference does not match one that is not`() {

        val types = Types()
        val nullable = TypeWord.abstract(TypeCode.ANY, nullable = true)
        val present = TypeWord.abstract(TypeCode.ANY, nullable = false)

        assertEquals(false to true, types.matches(nullable, present) to types.matches(present, nullable))
    }

    @Test
    fun `a concrete reference matches the abstract types above its composite kind`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val struct = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE) {}
        }
        val codes = listOf(TypeCode.STRUCT, TypeCode.EQ, TypeCode.ANY, TypeCode.ARRAY, TypeCode.FUNC, TypeCode.NONE)

        val actual = codes.filter { code ->
            canonicalizer.types.matches(TypeWord.concrete(struct, nullable = false), TypeWord.abstract(code, nullable = false))
        }

        assertEquals(listOf(TypeCode.STRUCT, TypeCode.EQ, TypeCode.ANY), actual)
    }

    @Test
    fun `only the bottom of its hierarchy matches a concrete reference`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val function = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                parameterCount(0)
            }
        }
        val codes = listOf(TypeCode.BOTTOM, TypeCode.NO_FUNC, TypeCode.FUNC, TypeCode.NONE)

        val actual = codes.filter { code ->
            canonicalizer.types.matches(TypeWord.abstract(code, nullable = true), TypeWord.concrete(function, nullable = true))
        }

        assertEquals(listOf(TypeCode.BOTTOM, TypeCode.NO_FUNC), actual)
    }

    @Test
    fun `a number does not match a reference`() {

        val types = Types()
        val number = TypeWord.I32
        val reference = TypeWord.abstract(TypeCode.ANY, nullable = true)

        assertFalse(types.matches(number, reference) || types.matches(reference, number))
    }

    @Test
    fun `a mutable field only matches the same type`() {

        val types = Types()
        val none = TypeWord.abstract(TypeCode.NONE, nullable = true)
        val any = TypeWord.abstract(TypeCode.ANY, nullable = true)

        val actual = listOf(
            types.matchesField(none, any),
            types.matchesField(none.mutable(), any.mutable()),
            types.matchesField(any.mutable(), any.mutable()),
            types.matchesField(any.mutable(), any),
        )

        assertEquals(listOf(true, false, true, false), actual)
    }

    @Test
    fun `a function matches with wider parameters and narrower results`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val none = TypeWord.abstract(TypeCode.NONE, nullable = true)
        val any = TypeWord.abstract(TypeCode.ANY, nullable = true)
        val (sub, sup) = listOf(any to none, none to any).map { (parameter, result) ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                    parameterCount(1)
                    type(parameter)
                    type(result)
                }
            }
        }

        val types = canonicalizer.types

        assertEquals(true to false, types.matchesComposite(sub, sup) to types.matchesComposite(sup, sub))
    }

    @Test
    fun `a struct matches one with fewer fields`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val (one, two) = listOf(1, 2).map { fieldCount ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE) {
                    repeat(fieldCount) { type(TypeWord.I32) }
                }
            }
        }

        val types = canonicalizer.types

        assertEquals(true to false, types.matchesComposite(two, one) to types.matchesComposite(one, two))
    }

    @Test
    fun `a struct does not match an array with the same field`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val (struct, array) = listOf(CompositeKind.Struct, CompositeKind.Array).map { kind ->
            canonicalizer.recursiveType(1) {
                subType(kind, final = true, superType = Types.NO_SUPER_TYPE) {
                    type(TypeWord.I32)
                }
            }
        }

        assertFalse(canonicalizer.types.matchesComposite(struct, array))
    }

    @Test
    fun `parameters and results are read apart`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                parameterCount(2)
                listOf(TypeCode.I32, TypeCode.I64, TypeCode.F32).forEach { code -> type(TypeWord.number(code)) }
            }
        }

        val types = canonicalizer.types
        val parameters = List(types.parameterCount(id)) { index -> types.parameter(id, index).code }
        val results = List(types.resultCount(id)) { index -> types.result(id, index).code }

        assertEquals(listOf(TypeCode.I32, TypeCode.I64) to listOf(TypeCode.F32), parameters to results)
    }

    @Test
    fun `a function type holds the parameters and results of its row`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE) {
                parameterCount(1)
                type(TypeWord.I32)
                type(TypeWord.F64)
            }
        }

        val actual = canonicalizer.types.functionType(id)

        assertEquals(TypeCode.I32 to TypeCode.F64, actual.parameters[0].code to actual.results[0].code)
    }

    @Test
    fun `isSubType follows the chain of super types`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        repeat(3) { index ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType = index - 1) {}
            }
        }

        val actual = List(3) { superType -> canonicalizer.types.isSubType(2, superType) }

        assertEquals(listOf(true, true, true), actual)
    }

    @Test
    fun `isSubType is false for a super type and for a sibling`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        listOf(Types.NO_SUPER_TYPE, 0, 0).forEachIndexed { index, superType ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = false, superType) {
                    repeat(index) { type(TypeWord.I32) }
                }
            }
        }

        val actual = listOf(0 to 1, 1 to 2, 2 to 1).map { (type, superType) -> canonicalizer.types.isSubType(type, superType) }

        assertEquals(listOf(false, false, false), actual)
    }
}
