package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.EQ_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.I31_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_TYPE
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
sealed interface ReferenceTest {

    data object Always : ReferenceTest

    data object Never : ReferenceTest

    data object NotFunction : ReferenceTest

    data class InstanceOf(val descriptor: String) : ReferenceTest

    data class Defined(val typeIndex: Int) : ReferenceTest

    data class FunctionType(val typeIndex: Int) : ReferenceTest
}

@InternalChasmApi
class ReferenceTests(
    moduleTypes: ModuleTypes,
) {
    private val types = moduleTypes.table
    private val typeIndexes = IntArray(types.size)

    init {
        for (typeIndex in moduleTypes.count - 1 downTo 0) {
            typeIndexes[moduleTypes.id(typeIndex)] = typeIndex
        }
    }

    fun test(type: TypeWord): ReferenceTest {
        return if (type.isConcrete) concreteTest(type.id) else abstractTest(type.code)
    }

    private fun abstractTest(code: Int): ReferenceTest {
        return when (code) {
            TypeCode.ANY -> ReferenceTest.NotFunction
            TypeCode.EXTERN -> ReferenceTest.Always
            TypeCode.EQ -> ReferenceTest.InstanceOf(EQ_REFERENCE)
            TypeCode.STRUCT -> ReferenceTest.InstanceOf(MANAGED_STRUCT)
            TypeCode.ARRAY -> ReferenceTest.InstanceOf(MANAGED_ARRAY)
            TypeCode.I31 -> ReferenceTest.InstanceOf(I31_REFERENCE)
            TypeCode.FUNC -> ReferenceTest.InstanceOf(MANAGED_FUNCTION)
            TypeCode.EXN -> ReferenceTest.InstanceOf(WASM_EXCEPTION_TYPE)
            TypeCode.NONE, TypeCode.NO_FUNC, TypeCode.NO_EXTERN, TypeCode.NO_EXN -> ReferenceTest.Never
            else -> error("no heap type has code $code")
        }
    }

    private fun concreteTest(id: Int): ReferenceTest {
        return if (types.compositeKind(id) == CompositeKind.Function) {
            ReferenceTest.FunctionType(typeIndexes[id])
        } else {
            ReferenceTest.Defined(typeIndexes[id])
        }
    }
}
