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

class SegmentOrderTest {

    @Test
    fun `a later data segment overwrites an earlier one where they overlap`() = integrationTest("segment_overlap") {

        val runner = runner()

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(98))), runner.invoke("read", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(88))), runner.invoke("read", listOf(NumberValue.I32(2))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(89))), runner.invoke("read", listOf(NumberValue.I32(3))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(101))), runner.invoke("read", listOf(NumberValue.I32(4))), engine.name())
    }

    @Test
    fun `a later element segment overwrites an earlier one where they overlap`() = integrationTest("segment_overlap") {

        val runner = runner()

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), runner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(4))), runner.invoke("call", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(3))), runner.invoke("call", listOf(NumberValue.I32(2))), engine.name())
    }

    @Test
    fun `an empty segment at the end of a memory and of a table instantiates`() = integrationTest("segment_end") {

        assertIs<ChasmResult.Success<*>>(runner().instance(), engine.name())
    }

    @Test
    fun `an empty segment past the end of a memory fails instantiation`() = integrationTest("segment_past_end") {

        assertTrapped(TrapReason.MEMORY_OUT_OF_BOUNDS, runner().instance(), engine.name())
    }

    @Test
    fun `an empty element segment past the end of a table fails instantiation`() = integrationTest("segment_table_past_end") {

        assertTrapped(TrapReason.TABLE_OUT_OF_BOUNDS, runner().instance(), engine.name())
    }

    @Test
    fun `segments written through two imports of one table apply in module order`() = integrationTest("segment_failure_owner") {

        val owner = runner()
        val exports = owner.exports().expect("owner exports")
        val table = assertNotNull(exports.table("table"), engine.name())

        val guest = join(owner, "segment_table_alias_guest", listOf(Import("owner", "table", table)))

        assertIs<ChasmResult.Success<*>>(guest.instance(), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(1))), owner.invoke("call", listOf(NumberValue.I32(0))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(2))), owner.invoke("call", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(3))), owner.invoke("call", listOf(NumberValue.I32(2))), engine.name())
    }

    @Test
    fun `an offset read from an imported global differs between two instances`() = integrationTest("segment_global_offset") {

        val first = runner { store ->
            listOf(Import("env", "offset", global(store, globalType(i32ValueType(), constMutability()), NumberValue.I32(3))))
        }
        val second = runner { store ->
            listOf(Import("env", "offset", global(store, globalType(i32ValueType(), constMutability()), NumberValue.I32(5))))
        }

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(122))), first.invoke("read", listOf(NumberValue.I32(3))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), first.invoke("read", listOf(NumberValue.I32(5))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(122))), second.invoke("read", listOf(NumberValue.I32(5))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(9))), first.invoke("call", listOf(NumberValue.I32(3))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(9))), second.invoke("call", listOf(NumberValue.I32(5))), engine.name())
    }

    @Test
    fun `segments written through two imports of one memory apply in module order`() = integrationTest("segment_alias") {

        val runner = runner { store ->
            val memory = memory(store, memoryType(i32AddressType(), limits(1u)))
            listOf(Import("env", "first", memory), Import("env", "second", memory))
        }

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(97))), runner.invoke("read", listOf(NumberValue.I32(1))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(98))), runner.invoke("read", listOf(NumberValue.I32(2))), engine.name())
        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(99))), runner.invoke("read", listOf(NumberValue.I32(3))), engine.name())
    }
}
