package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.fixture.type.abstractHeapType
import io.github.charlietap.chasm.fixture.type.arrayCompositeType
import io.github.charlietap.chasm.fixture.type.arrayType
import io.github.charlietap.chasm.fixture.type.concreteDefinedTypeHeapType
import io.github.charlietap.chasm.fixture.type.concreteRecursiveTypeIndexHeapType
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionCompositeType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.immutableFieldType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.packedStorageType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.refNonNullReferenceType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.VectorType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class PublicTypesTest {

    @Test
    fun `a type the table does not have is refused`() {

        val types = PublicTypes(moduleTypes(listOf(recursiveType())).table)

        assertFailsWith<NoSuchElementException> { types.definedType(TypeWord.UNKNOWN_ID) }
    }

    @Test
    fun `a recursive type comes back as the value it was made from`() {

        val earlier = recursiveType(listOf(openSubType(compositeType = arrayCompositeType(arrayType(immutableFieldType(packedStorageType()))))))
        val expected = recursiveType(
            listOf(
                openSubType(
                    heapTypes = listOf(concreteDefinedTypeHeapType(DefinedType(earlier, 0))),
                    compositeType = arrayCompositeType(),
                ),
                finalSubType(
                    compositeType = functionCompositeType(
                        functionType(
                            params = resultType(
                                listOf(
                                    i32ValueType(),
                                    ValueType.Vector(VectorType.V128),
                                    referenceValueType(refNonNullReferenceType(concreteRecursiveTypeIndexHeapType(0))),
                                ),
                            ),
                            results = resultType(listOf(referenceValueType(refNullReferenceType(concreteDefinedTypeHeapType(DefinedType(earlier, 0)))))),
                        ),
                    ),
                ),
            ),
        )
        val publicTypes = PublicTypes(types(listOf(earlier, expected)))

        assertEquals(DefinedType(expected, 1), publicTypes.definedType(2))
    }

    @Test
    fun `every abstract heap type comes back`() {

        val heapTypes = listOf(
            AbstractHeapType.Func,
            AbstractHeapType.NoFunc,
            AbstractHeapType.Extern,
            AbstractHeapType.NoExtern,
            AbstractHeapType.Exception,
            AbstractHeapType.NoException,
            AbstractHeapType.Any,
            AbstractHeapType.Eq,
            AbstractHeapType.Struct,
            AbstractHeapType.Array,
            AbstractHeapType.I31,
            AbstractHeapType.None,
        )
        val canonicalizer = PublicTypeCanonicalizer(TypeCanonicalizer(seed = 0))
        val publicTypes = PublicTypes(types())

        val actual = heapTypes.map { heapType ->
            publicTypes.referenceType(canonicalizer.word(refNullReferenceType(heapType))).heapType
        }

        assertEquals<List<AbstractHeapType>>(heapTypes, actual.filterIsInstance<AbstractHeapType>())
    }

    @Test
    fun `types that refer to the same recursive type share its value`() {

        val shared = recursiveType(listOf(finalSubType(compositeType = structCompositeType())))
        val reference = referenceValueType(refNullReferenceType(concreteDefinedTypeHeapType(DefinedType(shared, 0))))
        val function = recursiveType(listOf(finalSubType(compositeType = functionCompositeType(functionType(resultType(listOf(reference)))))))
        val publicTypes = PublicTypes(types(listOf(shared, function)))

        val values = List(2) { publicTypes.definedType(1).recursiveType }

        assertSame(values[0], values[1])
    }

    @Test
    fun `a global takes its mutability from the word`() {

        val publicTypes = PublicTypes(types())

        val actual = listOf(TypeWord.I32, TypeWord.I32.mutable()).map { word -> publicTypes.globalType(word) }

        val expected = listOf(
            globalType(i32ValueType(), constMutability()),
            globalType(i32ValueType(), varMutability()),
        )
        assertEquals(expected, actual)
    }

    @Test
    fun `a chain of ten thousand types does not overflow the stack`() {

        val canonicalizer = TypeCanonicalizer(seed = 0)
        repeat(10_000) { index ->
            val _ = canonicalizer.recursiveType(1) {
                subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE) {
                    if (index > 0) {
                        repeat(2) { type(TypeWord.concrete(firstId - 1, nullable = true)) }
                    }
                }
            }
        }

        val type = PublicTypes(canonicalizer.types).definedType(9_999)

        assertEquals(9_999, PublicTypeCanonicalizer(TypeCanonicalizer(seed = 1)).id(type))
    }
}
