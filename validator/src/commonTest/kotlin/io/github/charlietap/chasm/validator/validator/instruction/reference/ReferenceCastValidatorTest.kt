package io.github.charlietap.chasm.validator.validator.instruction.reference

import com.github.michaelbull.result.Err
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.fixture.ast.instruction.expression
import io.github.charlietap.chasm.fixture.ast.instruction.refCastInstruction
import io.github.charlietap.chasm.fixture.ast.instruction.refTestInstruction
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.table.concreteTypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.chasm.validator.error.FunctionValidatorError
import kotlin.test.Test
import kotlin.test.assertEquals

class ReferenceCastValidatorTest {

    @Test
    fun `ref test with an out of range type index is invalid`() {
        val module = module(
            types = moduleTypes(listOf(recursiveType())),
            functions = listOf(
                function(
                    body = expression(
                        listOf(refTestInstruction(concreteTypeWord(TypeWord.UNKNOWN_ID, nullable = true))),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(FunctionValidatorError.UnknownType), result)
    }

    @Test
    fun `ref cast with an out of range type index is invalid`() {
        val module = module(
            types = moduleTypes(listOf(recursiveType())),
            functions = listOf(
                function(
                    body = expression(
                        listOf(refCastInstruction(concreteTypeWord(TypeWord.UNKNOWN_ID, nullable = true))),
                    ),
                ),
            ),
        )

        val result = WasmModuleValidator(ModuleConfig(), module)

        assertEquals(Err(FunctionValidatorError.UnknownType), result)
    }
}
