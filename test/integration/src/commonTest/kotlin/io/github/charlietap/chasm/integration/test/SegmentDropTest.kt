package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.global
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.integration.COMPILED
import io.github.charlietap.chasm.integration.INTERPRETER
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class SegmentDropTest {

    @Test
    fun `an applied active data segment is empty afterwards`() = integrationTest("segment_drop") {

        val runner = runner()

        assertIs<ChasmResult.Success<*>>(runner.invoke("init_active", listOf(NumberValue.I32(0))), engine.name())
        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, runner.invoke("init_active", listOf(NumberValue.I32(1))), engine.name())
    }

    @Test
    fun `a passive data segment keeps its bytes`() = integrationTest("segment_drop") {

        val runner = runner()

        assertIs<ChasmResult.Success<*>>(runner.invoke("init_passive", listOf(NumberValue.I32(2))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(100))), runner.invoke("read", listOf(NumberValue.I32(9))), engine.name())
    }

    @Test
    fun `an applied active element segment and a declared one are empty afterwards`() = integrationTest("segment_drop") {

        val runner = runner()

        assertIs<ChasmResult.Success<*>>(runner.invoke("table_init_active", listOf(NumberValue.I32(0))), engine.name())
        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, runner.invoke("table_init_active", listOf(NumberValue.I32(1))), engine.name())
        assertIs<ChasmResult.Success<*>>(runner.invoke("table_init_declared", listOf(NumberValue.I32(0))), engine.name())
        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, runner.invoke("table_init_declared", listOf(NumberValue.I32(1))), engine.name())
    }

    @Test
    fun `a passive data segment after an active one is readable`() = integrationTest("data_passive_after_active") {

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(100))), runner().invoke("read_passive"), engine.name())
    }
}
