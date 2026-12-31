package io.github.charlietap.chasm.type.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypesTest {

    @Test
    fun `abstract heap types match the way the spec orders them`() {

        val superTypes = mapOf(
            TypeWord.ANY to listOf(TypeWord.ANY),
            TypeWord.EQ to listOf(TypeWord.EQ, TypeWord.ANY),
            TypeWord.I31 to listOf(TypeWord.I31, TypeWord.EQ, TypeWord.ANY),
            TypeWord.STRUCT to listOf(TypeWord.STRUCT, TypeWord.EQ, TypeWord.ANY),
            TypeWord.ARRAY to listOf(TypeWord.ARRAY, TypeWord.EQ, TypeWord.ANY),
            TypeWord.NONE to listOf(TypeWord.NONE, TypeWord.I31, TypeWord.STRUCT, TypeWord.ARRAY, TypeWord.EQ, TypeWord.ANY),
            TypeWord.FUNC to listOf(TypeWord.FUNC),
            TypeWord.NO_FUNC to listOf(TypeWord.NO_FUNC, TypeWord.FUNC),
            TypeWord.EXTERN to listOf(TypeWord.EXTERN),
            TypeWord.NO_EXTERN to listOf(TypeWord.NO_EXTERN, TypeWord.EXTERN),
            TypeWord.EXN to listOf(TypeWord.EXN),
            TypeWord.NO_EXN to listOf(TypeWord.NO_EXN, TypeWord.EXN),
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
            TypeWord.number(TypeWord.I32),
            TypeWord.number(TypeWord.V128),
            TypeWord.abstract(TypeWord.EXTERN, nullable = false),
            TypeWord.concrete(0, nullable = false),
        )

        assertTrue(words.all { word -> types.matches(TypeWord.Bottom, word) })
    }

    @Test
    fun `a nullable reference does not match one that is not`() {

        val types = Types()
        val nullable = TypeWord.abstract(TypeWord.ANY, nullable = true)
        val present = TypeWord.abstract(TypeWord.ANY, nullable = false)

        assertEquals(false to true, types.matches(nullable, present) to types.matches(present, nullable))
    }

    @Test
    fun `a concrete reference matches the abstract types above its composite kind`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val struct = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
            endSubType()
        }
        val codes = listOf(TypeWord.STRUCT, TypeWord.EQ, TypeWord.ANY, TypeWord.ARRAY, TypeWord.FUNC, TypeWord.NONE)

        val actual = codes.filter { code ->
            canonicalizer.types.matches(TypeWord.concrete(struct, nullable = false), TypeWord.abstract(code, nullable = false))
        }

        assertEquals(listOf(TypeWord.STRUCT, TypeWord.EQ, TypeWord.ANY), actual)
    }

    @Test
    fun `only the bottom of its hierarchy matches a concrete reference`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val function = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            count(0)
            endSubType()
        }
        val codes = listOf(TypeWord.BOTTOM, TypeWord.NO_FUNC, TypeWord.FUNC, TypeWord.NONE)

        val actual = codes.filter { code ->
            canonicalizer.types.matches(TypeWord.abstract(code, nullable = true), TypeWord.concrete(function, nullable = true))
        }

        assertEquals(listOf(TypeWord.BOTTOM, TypeWord.NO_FUNC), actual)
    }

    @Test
    fun `a number does not match a reference`() {

        val types = Types()
        val number = TypeWord.number(TypeWord.I32)
        val reference = TypeWord.abstract(TypeWord.ANY, nullable = true)

        assertFalse(types.matches(number, reference) || types.matches(reference, number))
    }

    @Test
    fun `a mutable field only matches the same type`() {

        val types = Types()
        val none = TypeWord.abstract(TypeWord.NONE, nullable = true)
        val any = TypeWord.abstract(TypeWord.ANY, nullable = true)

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
        val none = TypeWord.abstract(TypeWord.NONE, nullable = true)
        val any = TypeWord.abstract(TypeWord.ANY, nullable = true)
        val (sub, sup) = listOf(any to none, none to any).map { (parameter, result) ->
            canonicalizer.recursiveType(1) {
                subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
                count(1)
                put(parameter)
                put(result)
                endSubType()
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
                subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE)
                repeat(fieldCount) { put(TypeWord.number(TypeWord.I32)) }
                endSubType()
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
                subType(kind, final = true, superType = Types.NO_SUPER_TYPE)
                put(TypeWord.number(TypeWord.I32))
                endSubType()
            }
        }

        assertFalse(canonicalizer.types.matchesComposite(struct, array))
    }

    @Test
    fun `parameters and results are read apart`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            count(2)
            listOf(TypeWord.I32, TypeWord.I64, TypeWord.F32).forEach { code -> put(TypeWord.number(code)) }
            endSubType()
        }

        val types = canonicalizer.types
        val parameters = List(types.parameterCount(id)) { index -> types.parameter(id, index).code }
        val results = List(types.resultCount(id)) { index -> types.result(id, index).code }

        assertEquals(listOf(TypeWord.I32, TypeWord.I64) to listOf(TypeWord.F32), parameters to results)
    }

    @Test
    fun `a function type holds the parameters and results of its row`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        val id = canonicalizer.recursiveType(1) {
            subType(CompositeKind.Function, final = true, superType = Types.NO_SUPER_TYPE)
            count(1)
            put(TypeWord.number(TypeWord.I32))
            put(TypeWord.number(TypeWord.F64))
            endSubType()
        }

        val actual = canonicalizer.types.functionType(id)

        assertEquals(TypeWord.I32 to TypeWord.F64, actual.parameters[0].code to actual.results[0].code)
    }
}
