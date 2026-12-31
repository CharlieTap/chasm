package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.canonicalFunctionType
import io.github.charlietap.chasm.fixture.type.table.f32TypeWord
import io.github.charlietap.chasm.fixture.type.table.f64TypeWord
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class EntryShapeTest {

    @Test
    fun `function types that differ only in the heap type of a reference share a shape`() {

        val funcReferenceShape = shape(listOf(I32, reference(TypeCode.FUNC)), listOf(reference(TypeCode.ANY)))
        val externReferenceShape = shape(listOf(I32, reference(TypeCode.EXTERN)), listOf(reference(TypeCode.EXTERN)))

        assertEquals(funcReferenceShape, externReferenceShape)
        assertEquals(funcReferenceShape.hashCode(), externReferenceShape.hashCode())
    }

    @Test
    fun `a number and a reference in the same position do not share a shape`() {
        assertNotEquals(shape(listOf(I64), emptyList()), shape(listOf(reference(TypeCode.ANY)), emptyList()))
        assertNotEquals(shape(emptyList(), listOf(I64)), shape(emptyList(), listOf(reference(TypeCode.ANY))))
    }

    @Test
    fun `numbers of different kinds do not share a shape`() {
        assertNotEquals(shape(listOf(I32), emptyList()), shape(listOf(I64), emptyList()))
        assertNotEquals(shape(emptyList(), listOf(I32)), shape(emptyList(), listOf(F32)))
    }

    @Test
    fun `several results share a shape only when references sit in the same positions`() {

        val numberFirst = shape(emptyList(), listOf(I64, reference(TypeCode.FUNC)))
        val referenceFirst = shape(emptyList(), listOf(reference(TypeCode.FUNC), I64))

        assertNotEquals(numberFirst, referenceFirst)
        assertEquals(listOf(false, true), numberFirst.referenceResults)
        assertEquals(numberFirst, shape(emptyList(), listOf(I32, reference(TypeCode.EXTERN))))
    }

    @Test
    fun `fewer than two results carry no reference result flags`() {
        assertEquals(emptyList(), shape(emptyList(), listOf(reference(TypeCode.ANY))).referenceResults)
        assertEquals(emptyList(), shape(emptyList(), emptyList()).referenceResults)
    }

    @Test
    fun `past the parameter limit, functions passing the same arrays share a shape`() {

        val longs = shape(List(MAX_PARAMETERS + 1) { I64 }, emptyList())
        val ints = shape(List(MAX_PARAMETERS + 50) { I32 }, emptyList())
        val references = shape(List(MAX_PARAMETERS + 1) { reference(TypeCode.ANY) }, emptyList())

        assertEquals(longs, ints)
        assertEquals(ArgumentPassing.ValueArray, longs.passing)
        assertEquals(listOf("[J"), longs.arguments)
        assertEquals(ArgumentPassing.ValueAndReferenceArrays, references.passing)
        assertEquals(listOf("[J", "[Ljava/lang/Object;"), references.arguments)
    }

    @Test
    fun `a shape's typed call is the typed call of each function type it describes`() {

        val types = listOf(
            functionType(listOf(I32, reference(TypeCode.ANY)), listOf(F64)),
            functionType(List(MAX_PARAMETERS + 1) { I64 }, emptyList()),
            functionType(List(MAX_PARAMETERS + 1) { reference(TypeCode.ANY) }, listOf(I64, I64)),
        )

        types.forEach { type ->
            assertEquals(typedCall("LOwner;", type, OBJECT_TYPE), EntryShape(type, OBJECT_TYPE).typedCall("LOwner;"))
        }
    }

    @Test
    fun `a shape's typed call takes the context and depth before one descriptor per argument`() {

        val typedCall = shape(listOf(I32, reference(TypeCode.ANY)), listOf(F64)).typedCall("LOwner;")

        assertEquals(MethodRef("LOwner;", TYPED_CALL, listOf(CONTEXT_TYPE, "I", "I", OBJECT_TYPE), "D"), typedCall)
    }

    private fun shape(
        parameters: List<TypeWord>,
        results: List<TypeWord>,
    ): EntryShape {
        return EntryShape(functionType(parameters, results), OBJECT_TYPE)
    }

    private fun functionType(
        parameters: List<TypeWord>,
        results: List<TypeWord>,
    ): CanonicalFunctionType {
        return canonicalFunctionType(parameters, results)
    }

    private fun reference(code: Int): TypeWord {
        return abstractTypeWord(code, nullable = true)
    }

    private companion object {
        val I32 = i32TypeWord()
        val I64 = i64TypeWord()
        val F32 = f32TypeWord()
        val F64 = f64TypeWord()
    }
}
