package io.github.charlietap.chasm.compiler.backend.analysis.gc

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.abi.EQ_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.I31_REFERENCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.WASM_EXCEPTION_TYPE
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.structCompositeType
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.concreteTypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals

class ReferenceTestsTest {

    private val types = module("reference_tests").types

    private val referenceTests = ReferenceTests(types)

    @Test
    fun `any matches everything but functions`() {
        assertEquals(ReferenceTest.NotFunction, abstractTest(TypeCode.ANY))
    }

    @Test
    fun `extern matches every reference`() {
        assertEquals(ReferenceTest.Always, abstractTest(TypeCode.EXTERN))
    }

    @Test
    fun `eq tests against the eq base class`() {
        assertEquals(ReferenceTest.InstanceOf(EQ_REFERENCE), abstractTest(TypeCode.EQ))
    }

    @Test
    fun `struct tests against the struct base class`() {
        assertEquals(ReferenceTest.InstanceOf(MANAGED_STRUCT), abstractTest(TypeCode.STRUCT))
    }

    @Test
    fun `array tests against the array base class`() {
        assertEquals(ReferenceTest.InstanceOf(MANAGED_ARRAY), abstractTest(TypeCode.ARRAY))
    }

    @Test
    fun `i31 tests against the i31 class`() {
        assertEquals(ReferenceTest.InstanceOf(I31_REFERENCE), abstractTest(TypeCode.I31))
    }

    @Test
    fun `func tests against the function base class`() {
        assertEquals(ReferenceTest.InstanceOf(MANAGED_FUNCTION), abstractTest(TypeCode.FUNC))
    }

    @Test
    fun `exn tests against the exception class`() {
        assertEquals(ReferenceTest.InstanceOf(WASM_EXCEPTION_TYPE), abstractTest(TypeCode.EXN))
    }

    @Test
    fun `none matches no reference`() {
        assertEquals(ReferenceTest.Never, abstractTest(TypeCode.NONE))
    }

    @Test
    fun `nofunc matches no reference`() {
        assertEquals(ReferenceTest.Never, abstractTest(TypeCode.NO_FUNC))
    }

    @Test
    fun `noextern matches no reference`() {
        assertEquals(ReferenceTest.Never, abstractTest(TypeCode.NO_EXTERN))
    }

    @Test
    fun `noexn matches no reference`() {
        assertEquals(ReferenceTest.Never, abstractTest(TypeCode.NO_EXN))
    }

    @Test
    fun `a concrete struct type tests against its defined type`() {
        assertEquals(ReferenceTest.Defined(POINT), concreteTest(POINT))
    }

    @Test
    fun `a concrete array type tests against its defined type`() {
        assertEquals(ReferenceTest.Defined(POINTS), concreteTest(POINTS))
    }

    @Test
    fun `a function type tests by runtime type`() {
        assertEquals(ReferenceTest.FunctionType(CALLBACK), concreteTest(CALLBACK))
    }

    @Test
    fun `a concrete type repeated in a module tests as its first declaration`() {

        val point = finalSubType(compositeType = structCompositeType())
        val repeated = moduleTypes(listOf(recursiveType(listOf(point)), recursiveType(listOf(point))))

        assertEquals(ReferenceTest.Defined(0), ReferenceTests(repeated).test(concreteTypeWord(repeated.id(1))))
    }

    private fun abstractTest(code: Int): ReferenceTest {
        return referenceTests.test(abstractTypeWord(code))
    }

    private fun concreteTest(typeIndex: Int): ReferenceTest {
        return referenceTests.test(concreteTypeWord(types.id(typeIndex)))
    }

    private fun module(name: String): Module {

        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }

        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val POINT = 0
        const val CALLBACK = 1
        const val POINTS = 2
    }
}
