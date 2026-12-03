package io.github.charlietap.chasm.validator

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.instruction.Instruction
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ParametricInstruction
import io.github.charlietap.chasm.ast.instruction.VariableInstruction
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.ast.module.type
import io.github.charlietap.chasm.fixture.type.definedType
import io.github.charlietap.chasm.fixture.type.functionRecursiveType
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class IncrementalWasmModuleValidatorTest {

    @Test
    fun `a valid function validates as it does serially`() {
        val body = listOf(ControlInstruction.Nop, ControlInstruction.Nop)

        assertEquals(Ok(Unit), validateIncrementally(body))
        assertTrue(validateSerially(body).isOk)
    }

    @Test
    fun `an invalid function reports the error a serial validator does`() {
        val body = listOf(ControlInstruction.Nop, ParametricInstruction.Drop)

        val incremental = validateIncrementally(body)

        assertTrue(incremental.isErr)
        assertEquals(validateSerially(body).toString(), incremental.toString())
    }

    @Test
    fun `a function must leave nothing but its results`() {
        val body = listOf(NumericInstruction.I32Const(1))

        val incremental = validateIncrementally(body)

        assertTrue(incremental.isErr)
        assertEquals(validateSerially(body).toString(), incremental.toString())
    }

    @Test
    fun `the first invalid function is reported even when a later one fails first`() {
        val readsAMissingLocal = Expression(listOf(VariableInstruction.LocalGet(Index.LocalIndex(5u)), ParametricInstruction.Drop))
        val leavesAnOperand = Expression(listOf(NumericInstruction.I32Const(1)))
        val recursiveType = functionRecursiveType()
        val module = module(
            types = listOf(type(recursiveType = recursiveType)),
            definedTypes = listOf(definedType(recursiveType = recursiveType)),
            functions = listOf(
                function(idx = Index.FunctionIndex(0u)),
                function(idx = Index.FunctionIndex(1u), body = readsAMissingLocal),
                function(idx = Index.FunctionIndex(2u), body = leavesAnOperand),
            ),
        )
        val validator = IncrementalWasmModuleValidator(ModuleConfig())
        assertTrue(validator.validatePrelude(module, null))
        val functionValidator = validator.functionValidator()

        functionValidator.validate(2, emptyList(), leavesAnOperand)
        functionValidator.validate(1, emptyList(), readsAMissingLocal)
        functionValidator.validate(0, emptyList(), Expression(listOf(ControlInstruction.Nop)))
        validator.validateRemainder(emptyList())

        val result = validator.result(module)
        assertTrue(result.isErr)
        assertEquals(WasmModuleValidator(ModuleConfig(), module).toString(), result.toString())
        assertNotEquals(validateSerially(leavesAnOperand.instructions).toString(), result.toString())
    }

    @Test
    fun `an invalid function does not affect a function validated after it`() {
        val leavesAnOperand = Expression(listOf(NumericInstruction.I32Const(1), VariableInstruction.LocalGet(Index.LocalIndex(5u))))
        val recursiveType = functionRecursiveType()
        val module = module(
            types = listOf(type(recursiveType = recursiveType)),
            definedTypes = listOf(definedType(recursiveType = recursiveType)),
            functions = listOf(
                function(idx = Index.FunctionIndex(0u)),
                function(idx = Index.FunctionIndex(1u), body = leavesAnOperand),
            ),
        )
        val validator = IncrementalWasmModuleValidator(ModuleConfig())
        assertTrue(validator.validatePrelude(module, null))
        val functionValidator = validator.functionValidator()

        functionValidator.validate(1, emptyList(), leavesAnOperand)
        functionValidator.validate(0, emptyList(), Expression(listOf(ControlInstruction.Nop)))
        validator.validateRemainder(emptyList())

        val serial = WasmModuleValidator(ModuleConfig(), module)
        assertEquals(serial.toString(), validator.result(module).toString())
        assertNotEquals(validateSerially(listOf(NumericInstruction.I32Const(1))).toString(), serial.toString())
    }

    @Test
    fun `the prelude and remainder of a valid module validate`() {
        val module = module()
        val validator = IncrementalWasmModuleValidator(ModuleConfig())

        assertTrue(validator.validatePrelude(module, null))
        validator.validateRemainder(emptyList())

        assertEquals(Ok(Unit), validator.result(module))
    }

    @Test
    fun `a module nobody followed is validated serially`() {
        val validator = IncrementalWasmModuleValidator(ModuleConfig())

        assertEquals(Ok(Unit), validator.result(module()))
        assertTrue(validator.result(module(Expression(listOf(ParametricInstruction.Drop)))).isErr)
    }

    private fun validateIncrementally(body: List<Instruction>): Result<Unit, ModuleValidatorError> {
        val module = module()
        val validator = IncrementalWasmModuleValidator(ModuleConfig())
        assertTrue(validator.validatePrelude(module, null))

        validator.functionValidator().validate(0, emptyList(), Expression(body))
        validator.validateRemainder(emptyList())

        return validator.result(module)
    }

    private fun validateSerially(body: List<Instruction>): Result<Module, ModuleValidatorError> =
        WasmModuleValidator(ModuleConfig(), module(Expression(body)))

    /** A module with one function of type `[] -> []`. */
    private fun module(body: Expression = Expression(emptyList())): Module {
        val recursiveType = functionRecursiveType()
        return module(
            types = listOf(type(recursiveType = recursiveType)),
            definedTypes = listOf(definedType(recursiveType = recursiveType)),
            functions = listOf(function(body = body)),
        )
    }
}
