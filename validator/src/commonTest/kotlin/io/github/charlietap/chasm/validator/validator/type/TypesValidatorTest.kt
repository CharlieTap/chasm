package io.github.charlietap.chasm.validator.validator.type

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.type.concreteRecursiveTypeIndexHeapType
import io.github.charlietap.chasm.fixture.type.immutableFieldType
import io.github.charlietap.chasm.fixture.type.openSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.InvalidType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.Rejection
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import kotlin.test.Test
import kotlin.test.assertEquals

class TypesValidatorTest {

    @Test
    fun `reports why a type was rejected`() {

        val results = Rejection.entries.map { reason ->
            val types = moduleTypes(invalid = InvalidType(typeIndex = 3, reason = reason))
            WasmModuleValidator(ModuleConfig(), module(types = types))
        }

        val expected = Rejection.entries.map { reason ->
            Err(TypeValidatorError.InvalidType(typeIndex = 3, reason = reason))
        }
        assertEquals(expected, results)
    }

    @Test
    fun `a sub type of a final type is invalid`() {

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(2) {
            subType(CompositeKind.Struct, final = true, superType = Types.NO_SUPER_TYPE) {}
            subType(CompositeKind.Struct, final = true, superType = firstId) {}
        }
        val module = module(types = ModuleTypes(canonicalizer.types, intArrayOf(0, 1), invalid = null))

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }

    @Test
    fun `a sub type with fewer fields than its super type is invalid`() {

        val canonicalizer = TypeCanonicalizer()
        val _ = canonicalizer.recursiveType(2) {
            subType(CompositeKind.Struct, final = false, superType = Types.NO_SUPER_TYPE) {
                type(TypeWord.I32)
            }
            subType(CompositeKind.Struct, final = true, superType = firstId) {}
        }
        val module = module(types = ModuleTypes(canonicalizer.types, intArrayOf(0, 1), invalid = null))

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }

    @Test
    fun `sub types whose fields refer to earlier sub types are valid`() {

        val pairs = 2_000
        val subTypes = (0 until pairs).flatMap { pair ->
            val fields = { offset: Int ->
                if (pair == 0) {
                    structType()
                } else {
                    val heapType = concreteRecursiveTypeIndexHeapType((pair - 1) * 2 + offset)
                    val valueType = ValueType.Reference(refNullReferenceType(heapType))
                    structType(listOf(immutableFieldType(valueStorageType(valueType), Mutability.Const)))
                }
            }
            listOf(
                openSubType(compositeType = structCompositeType(fields(0))),
                openSubType(
                    heapTypes = listOf(concreteRecursiveTypeIndexHeapType(pair * 2)),
                    compositeType = structCompositeType(fields(1)),
                ),
            )
        }
        val module = module(types = moduleTypes(listOf(recursiveType(subTypes))))

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Ok(module), result)
    }
}
