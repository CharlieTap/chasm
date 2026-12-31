package io.github.charlietap.chasm.runtime.operations

import io.github.charlietap.chasm.fixture.runtime.execution.executionContext
import io.github.charlietap.chasm.fixture.runtime.type.referenceTypeTest
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.concreteTypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.runtime.encoder.RV_SHIFT_BITS
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_ARRAY
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_EXCEPTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_EXTERN
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_FUNCTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_HOST
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_I31
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_NULL
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_STRUCT
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.ConcreteHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.StructType
import io.github.charlietap.chasm.type.SubType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.table.TypeCode
import kotlin.test.Test
import kotlin.test.assertEquals

class CasterTest {

    @Test
    fun `abstract reference tests use the expected runtime tags`() {
        val context = executionContext()
        val cases = listOf(
            TypeCode.FUNC to setOf(RV_TYPE_FUNCTION),
            TypeCode.EXTERN to setOf(RV_TYPE_EXTERN),
            TypeCode.EXN to setOf(RV_TYPE_EXCEPTION),
            TypeCode.ANY to setOf(RV_TYPE_I31, RV_TYPE_STRUCT, RV_TYPE_ARRAY, RV_TYPE_HOST),
            TypeCode.EQ to setOf(RV_TYPE_I31, RV_TYPE_STRUCT, RV_TYPE_ARRAY),
            TypeCode.I31 to setOf(RV_TYPE_I31),
            TypeCode.STRUCT to setOf(RV_TYPE_STRUCT),
            TypeCode.ARRAY to setOf(RV_TYPE_ARRAY),
            TypeCode.NO_FUNC to emptySet(),
            TypeCode.NO_EXTERN to emptySet(),
            TypeCode.NO_EXN to emptySet(),
            TypeCode.NONE to emptySet(),
        )

        cases.forEach { (heapType, acceptedTags) ->
            val test = referenceTypeTest(abstractTypeWord(heapType))
            REFERENCE_TAGS.forEach { tag ->
                assertEquals(tag in acceptedTags, Caster(tag, test, context), "$heapType against tag $tag")
            }
        }
    }

    @Test
    fun `null only passes nullable reference tests`() {
        val context = executionContext()
        val nonNull = referenceTypeTest(abstractTypeWord(TypeCode.ANY))
        val nullable = referenceTypeTest(abstractTypeWord(TypeCode.ANY, nullable = true))

        assertEquals(false, Caster(RV_TYPE_NULL, nonNull, context))
        assertEquals(true, Caster(RV_TYPE_NULL, nullable, context))
    }

    @Test
    fun `concrete reference tests use canonical subtype displays`() {
        val store = Store()
        val context = executionContext(store = store)
        val runtimeTypes = store.types.allocate(moduleTypes(structChain()))!!
        val leafReference = store.heap.allocateStruct(runtimeTypes.rtt(1), LongArray(0))
        val rootReference = store.heap.allocateStruct(runtimeTypes.rtt(0), LongArray(0))
        val rootTest = referenceTypeTest(concreteTypeWord(runtimeTypes.rtt(0).value))
        val leafTest = referenceTypeTest(concreteTypeWord(runtimeTypes.rtt(1).value))

        assertEquals(true, Caster(leafReference, rootTest, context))
        assertEquals(true, Caster(leafReference, leafTest, context))
        assertEquals(false, Caster(rootReference, leafTest, context))
    }

    @Test
    fun `concrete struct casts reject wrong kind forged interior and stale values`() {
        val store = Store()
        val context = executionContext(store = store)
        val runtimeTypes = store.types.allocate(moduleTypes(listOf(twoFieldStruct())))!!
        val reference = store.heap.allocateStruct(runtimeTypes.rtt(0), longArrayOf(1L, 2L))
        val test = referenceTypeTest(concreteTypeWord(runtimeTypes.rtt(0).value))
        val interior = reference + (1L shl RV_SHIFT_BITS)
        val forged = (500_000L shl RV_SHIFT_BITS) or RV_TYPE_STRUCT
        val wrongKind = (reference and RV_TYPE_STRUCT.inv()) or RV_TYPE_ARRAY

        assertEquals(true, Caster(reference, test, context))
        assertEquals(-1, store.heap.structRuntimeTypeIdOrNegative(interior))
        assertEquals(-1, store.heap.structRuntimeTypeIdOrNegative(forged))
        assertEquals(-1, store.heap.structRuntimeTypeIdOrNegative(wrongKind))
        assertEquals(false, Caster(interior, test, context))
        assertEquals(false, Caster(forged, test, context))
        assertEquals(false, Caster(wrongKind, test, context))

        store.heap.collectGarbage(store)

        assertEquals(-1, store.heap.structRuntimeTypeIdOrNegative(reference))
        assertEquals(false, Caster(reference, test, context))
    }

    private companion object {
        val REFERENCE_TAGS = listOf(
            RV_TYPE_I31,
            RV_TYPE_STRUCT,
            RV_TYPE_ARRAY,
            RV_TYPE_FUNCTION,
            RV_TYPE_HOST,
            RV_TYPE_EXCEPTION,
            RV_TYPE_EXTERN,
        )

        fun structChain(): List<RecursiveType> {
            val root = recursiveStruct(parent = null)
            val leaf = recursiveStruct(parent = DefinedType(root, 0))
            return listOf(root, leaf)
        }

        fun twoFieldStruct() = RecursiveType(
            subTypes = listOf(
                SubType.Final(
                    superTypes = emptyList(),
                    compositeType = CompositeType.Struct(
                        StructType(
                            List(2) {
                                FieldType(
                                    StorageType.Value(ValueType.Number(NumberType.I64)),
                                    Mutability.Var,
                                )
                            },
                        ),
                    ),
                ),
            ),
        )

        fun recursiveStruct(parent: DefinedType?) = RecursiveType(
            subTypes = listOf(
                SubType.Open(
                    superTypes = parent?.let { superType -> listOf(ConcreteHeapType.Defined(superType)) }.orEmpty(),
                    compositeType = CompositeType.Struct(StructType(emptyList())),
                ),
            ),
        )
    }
}
