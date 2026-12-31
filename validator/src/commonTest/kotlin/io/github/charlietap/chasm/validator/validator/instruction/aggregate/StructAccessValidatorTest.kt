package io.github.charlietap.chasm.validator.validator.instruction.aggregate

import com.github.michaelbull.result.Err
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ParametricInstruction
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.fixture.ast.instruction.expression
import io.github.charlietap.chasm.fixture.ast.instruction.structGetInstruction
import io.github.charlietap.chasm.fixture.ast.instruction.structGetSignedInstruction
import io.github.charlietap.chasm.fixture.ast.instruction.structGetUnsignedInstruction
import io.github.charlietap.chasm.fixture.ast.instruction.structSetInstruction
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.fixture.type.mutableFieldType
import io.github.charlietap.chasm.fixture.type.packedStorageType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.structType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.valueStorageType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.chasm.validator.error.TypeValidatorError
import kotlin.test.Test
import kotlin.test.assertEquals

class StructAccessValidatorTest {

    @Test
    fun `struct get of an operand that is not the struct is invalid`() {

        val field = mutableFieldType(valueStorageType(), Mutability.Var)
        val struct = finalSubType(compositeType = structCompositeType(structType(listOf(field))))
        val module = module(
            types = moduleTypes(listOf(functionRecursiveType(), recursiveType(listOf(struct)))),
            functions = listOf(
                function(
                    body = expression(
                        listOf(
                            NumericInstruction.I32Const(0),
                            structGetInstruction(typeIndex(1u)),
                            ParametricInstruction.Drop,
                        ),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }

    @Test
    fun `signed struct get of an operand that is not the struct is invalid`() {

        val field = mutableFieldType(packedStorageType(), Mutability.Var)
        val struct = finalSubType(compositeType = structCompositeType(structType(listOf(field))))
        val module = module(
            types = moduleTypes(listOf(functionRecursiveType(), recursiveType(listOf(struct)))),
            functions = listOf(
                function(
                    body = expression(
                        listOf(
                            NumericInstruction.I32Const(0),
                            structGetSignedInstruction(typeIndex(1u)),
                            ParametricInstruction.Drop,
                        ),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }

    @Test
    fun `unsigned struct get of an operand that is not the struct is invalid`() {

        val field = mutableFieldType(packedStorageType(), Mutability.Var)
        val struct = finalSubType(compositeType = structCompositeType(structType(listOf(field))))
        val module = module(
            types = moduleTypes(listOf(functionRecursiveType(), recursiveType(listOf(struct)))),
            functions = listOf(
                function(
                    body = expression(
                        listOf(
                            NumericInstruction.I32Const(0),
                            structGetUnsignedInstruction(typeIndex(1u)),
                            ParametricInstruction.Drop,
                        ),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }

    @Test
    fun `struct set of an operand that is not the struct is invalid`() {

        val field = mutableFieldType(valueStorageType(), Mutability.Var)
        val struct = finalSubType(compositeType = structCompositeType(structType(listOf(field))))
        val module = module(
            types = moduleTypes(listOf(functionRecursiveType(), recursiveType(listOf(struct)))),
            functions = listOf(
                function(
                    body = expression(
                        listOf(
                            NumericInstruction.I32Const(0),
                            NumericInstruction.I32Const(0),
                            structSetInstruction(typeIndex(1u)),
                        ),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(TypeValidatorError.TypeMismatch), result)
    }
}
