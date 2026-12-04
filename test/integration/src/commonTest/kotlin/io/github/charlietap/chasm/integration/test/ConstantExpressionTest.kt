package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.config.bytes
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.global
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.ValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class ConstantExpressionTest {

    @Test
    fun `a global initialised from an imported reference global holds the same host object in each instance`() = integrationTest("constant_reference_global") {

        val first = Any()
        val second = Any()
        val type = globalType(ValueType.Reference(refNullReferenceType(AbstractHeapType.Extern)), constMutability())

        val firstRunner = runner { store -> listOf(Import("env", "host", global(store, type, ReferenceValue.Extern(first)))) }
        val secondRunner = runner { store -> listOf(Import("env", "host", global(store, type, ReferenceValue.Extern(second)))) }

        val firstCopy = firstRunner.invoke("copy").expect("copy")
        val secondCopy = secondRunner.invoke("copy").expect("copy")

        assertSame(first, assertIs<ReferenceValue.Extern>(firstCopy.single(), engine.name()).value, engine.name())
        assertSame(second, assertIs<ReferenceValue.Extern>(secondCopy.single(), engine.name()).value, engine.name())
    }

    @Test
    fun `a global built from nested aggregates holds distinct objects with their own fields`() = integrationTest("constant_nested_aggregate") {

        val runner = runner()

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(7))), runner.invoke("inner", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(9))), runner.invoke("inner", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), runner.invoke("same"), engine.name())
    }

    @Test
    fun `two instances of a module with aggregate constants each get their own`() = integrationTest("constant_nested_aggregate") {

        val first = runner()
        val second = join(first, "constant_nested_aggregate")

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(7))), first.invoke("inner", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(7))), second.invoke("inner", listOf(NumberValue.I32(0))), engine.name())
    }

    @Test
    fun `an element segment nothing names is still evaluated`() = integrationTest("constant_unused_element") {

        val limited = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 65536.bytes)))

        assertTrapped(TrapReason.GUEST_HEAP_EXHAUSTED, runner(limited).instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), runner().invoke("run"), engine.name())
    }
}
