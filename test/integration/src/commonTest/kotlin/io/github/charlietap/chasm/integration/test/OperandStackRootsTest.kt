package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.config.KB
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.collect
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import kotlin.test.Test
import kotlin.test.assertEquals

class OperandStackRootsTest {

    @Test
    fun `an operand survives a guest allocation that collects after a call has returned`() = integrationTest("operand_stack_roots") {

        val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 64.KB)))
        val runner = runner(config)

        val result = runner.invoke("allocation_after_call", listOf(NumberValue.I32(64)))

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), result, engine.name())
    }

    @Test
    fun `an operand survives a guest allocation that collects after a catch`() = integrationTest("operand_stack_roots") {

        val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 64.KB)))
        val runner = runner(config)

        val result = runner.invoke("allocation_after_catch", listOf(NumberValue.I32(64)))

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), result, engine.name())
    }

    @Test
    fun `an operand survives a host collection after a call has returned`() = integrationTest("operand_stack_roots_host") {

        val callback = HostFunction { _, _ -> collect() }
        val runner = runner { store ->
            listOf(Import("host", "callback", function(store, functionType(), callback)))
        }

        val result = runner.invoke("host_call_after_call")

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), result, engine.name())
    }

    @Test
    fun `an operand survives a collection in a guest call the host makes after a call has returned`() = integrationTest("operand_stack_roots_host") {

        val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 64.KB)))
        lateinit var instance: Instance
        val callback = HostFunction { _, _ ->
            function(instance, "churn")(listOf(NumberValue.I32(64))).expect("churn")
        }
        val runner = runner(config) { store ->
            listOf(Import("host", "callback", function(store, functionType(), callback)))
        }
        instance = runner.instance().expect("instantiate")

        val result = runner.invoke("host_call_after_call")

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), result, engine.name())
    }
}
