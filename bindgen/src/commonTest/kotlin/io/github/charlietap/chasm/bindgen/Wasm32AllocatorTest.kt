package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.allocatorModule
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class Wasm32AllocatorTest {

    @Test
    fun an_allocation_is_freed_after_its_block() = runTest {

        val instance = instantiate(allocatorModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val live = instance.global("live")
        val allocator = Wasm32Allocator(instance, "alloc", "free")

        val liveInside = allocator.withAllocation(8) { live.readI32() }

        assertEquals(1, liveInside)
        assertEquals(0, live.readI32())
    }

    @Test
    fun an_allocation_is_freed_when_its_block_throws() = runTest {

        val instance = instantiate(allocatorModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val live = instance.global("live")
        val allocator = Wasm32Allocator(instance, "alloc", "free")
        val failure = IllegalArgumentException("block")

        val thrown = assertFailsWith<IllegalArgumentException> {
            allocator.withAllocation(8) { throw failure }
        }

        assertSame(failure, thrown)
        assertEquals(0, live.readI32())
    }

    @Test
    fun a_failing_free_is_suppressed_in_the_blocks_failure() = runTest {

        val instance = instantiate(allocatorModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val allocator = Wasm32Allocator(instance, "alloc", "free")
        val failure = IllegalArgumentException("block")
        val _ = assertFailsWith<IllegalStateException> { allocator.free(0) }

        val thrown = assertFailsWith<IllegalArgumentException> {
            allocator.withAllocation(0) { throw failure }
        }

        assertSame(failure, thrown)
        assertEquals(1, thrown.suppressedExceptions.size)
    }
}
