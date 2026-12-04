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
import io.github.charlietap.chasm.integration.INTERPRETER
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class FailedInstantiationTest {

    @Test
    fun `a data segment after the failing one keeps its bytes for an escaped function`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_failure_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(99))), owner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
    }

    @Test
    fun `the failing data segment keeps its bytes for an escaped function`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_failure_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(120))), owner.invoke("call", listOf(NumberValue.I32(3))), engine.name())
    }

    @Test
    fun `a declarative element segment is dropped at its own position`() = integrationTest(
        script = "segment_failure_owner",
        exclusions = mapOf(INTERPRETER to setOf("segment_failure_owner")),
    ) {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_declared_drop_guest", listOf(Import("owner", "table", table)))

        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, owner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), owner.invoke("call", listOf(NumberValue.I32(1))), engine.name())
    }

    @Test
    fun `no data segment is applied when an element segment fails`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_table_failure_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), owner.invoke("read", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(98))), owner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
    }

    @Test
    fun `writes made before the failing segment stay in the shared memory and table`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_failure_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(97))), owner.invoke("read", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), owner.invoke("read", listOf(NumberValue.I32(8))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), owner.invoke("read", listOf(NumberValue.I32(65534))), engine.name())
    }

    @Test
    fun `a data segment applied before the failure is empty for an escaped function`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_failure_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, guest.instance(), engine.name())
        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, owner.invoke("call", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(7))), owner.invoke("call", listOf(NumberValue.I32(2))), engine.name())
    }

    @Test
    fun `every active segment is applied and empty when the start function traps`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val memory = assertNotNull(exports.memory("memory"), engine.name())
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_start_trap_guest", listOf(Import("owner", "memory", memory), Import("owner", "table", table)))

        assertTrapped(TrapReason.UNREACHABLE, guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(97))), owner.invoke("read", listOf(NumberValue.I32(0))), engine.name())
        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, owner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
    }
}
