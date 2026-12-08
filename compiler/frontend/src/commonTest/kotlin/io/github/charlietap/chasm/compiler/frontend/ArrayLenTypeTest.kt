package io.github.charlietap.chasm.compiler.frontend

import com.github.michaelbull.result.unwrap
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.type.arrayCompositeType
import io.github.charlietap.chasm.fixture.type.arrayType
import io.github.charlietap.chasm.fixture.type.concreteDefinedTypeHeapType
import io.github.charlietap.chasm.fixture.type.concreteRecursiveTypeIndexHeapType
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i16PackedType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.immutableFieldType
import io.github.charlietap.chasm.fixture.type.mutableFieldType
import io.github.charlietap.chasm.fixture.type.packedStorageType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.refNonNullReferenceType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.referenceValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.RecursiveType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import io.github.charlietap.chasm.cir.AggregateInstruction as CirAggregateInstruction

class ArrayLenTypeTest {

    @Test
    fun `array length of a concrete array type carries its element storage`() {

        val ints = definedType(
            recursiveType = recursiveType(
                subTypes = listOf(finalSubType(compositeType = arrayCompositeType(arrayType(mutableFieldType(valueStorageType(i32ValueType())))))),
            ),
            typeIndex = 0,
        )
        val length = definedType(
            recursiveType = functionRecursiveType(
                functionType(
                    params = resultType(listOf(referenceValueType(refNonNullReferenceType(concreteDefinedTypeHeapType(ints))))),
                    results = resultType(listOf(i32ValueType())),
                ),
            ),
            typeIndex = 1,
        )
        val module = module(
            definedTypes = listOf(ints, length),
            functions = listOf(
                function(
                    typeIndex = Index.TypeIndex(1u),
                    body = Expression(listOf(VariableInstruction.LocalGet(Index.LocalIndex(0u)), AggregateInstruction.ArrayLen)),
                ),
            ),
        )

        val code = ModuleCompiler(module).unwrap().functions[0].instructions.toList()

        assertEquals(ArrayElement.I32, code.filterIsInstance<CirAggregateInstruction.ArrayLenS>().single().element)
    }

    @Test
    fun `array length of an array type reached from inside its recursive group carries its element storage`() {

        val group = recursiveType(
            subTypes = listOf(
                finalSubType(compositeType = structCompositeType(structType(listOf(immutableFieldType(valueStorageType(referenceValueType(refNonNullReferenceType(concreteRecursiveTypeIndexHeapType(1))))))))),
                finalSubType(compositeType = arrayCompositeType(arrayType(mutableFieldType(packedStorageType(i16PackedType()))))),
            ),
            state = RecursiveType.State.CLOSED,
        )
        val holder = definedType(recursiveType = group, recursiveTypeIndex = 0, typeIndex = 0)
        val ints = definedType(recursiveType = group, recursiveTypeIndex = 1, typeIndex = 1)
        val length = definedType(
            recursiveType = functionRecursiveType(
                functionType(
                    params = resultType(listOf(referenceValueType(refNonNullReferenceType(concreteDefinedTypeHeapType(holder))))),
                    results = resultType(listOf(i32ValueType())),
                ),
            ),
            typeIndex = 2,
        )
        val module = module(
            definedTypes = listOf(holder, ints, length),
            functions = listOf(
                function(
                    typeIndex = Index.TypeIndex(2u),
                    body = Expression(
                        listOf(
                            VariableInstruction.LocalGet(Index.LocalIndex(0u)),
                            AggregateInstruction.StructGet(Index.TypeIndex(0u), Index.FieldIndex(0u)),
                            AggregateInstruction.ArrayLen,
                        ),
                    ),
                ),
            ),
        )

        val code = ModuleCompiler(module).unwrap().functions[0].instructions.toList()

        assertEquals(ArrayElement.I16, code.filterIsInstance<CirAggregateInstruction.ArrayLenS>().single().element)
    }

    @Test
    fun `array length of an abstract array reference carries no element storage`() {

        val length = definedType(
            recursiveType = functionRecursiveType(
                functionType(
                    params = resultType(listOf(referenceValueType(refNullReferenceType(AbstractHeapType.Array)))),
                    results = resultType(listOf(i32ValueType())),
                ),
            ),
        )
        val module = module(
            definedTypes = listOf(length),
            functions = listOf(function(body = Expression(listOf(VariableInstruction.LocalGet(Index.LocalIndex(0u)), AggregateInstruction.ArrayLen)))),
        )

        val code = ModuleCompiler(module).unwrap().functions[0].instructions.toList()

        assertNull(code.filterIsInstance<CirAggregateInstruction.ArrayLenS>().single().element)
    }
}
