package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.driver.CompileFailure
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class DexFixtureTest {

    @Test
    fun `scalar fixture generates`() = golden("scalar")

    @Test
    fun `control fixture generates`() = golden("control")

    @Test
    fun `memory fixture generates`() = golden("memory")

    @Test
    fun `memory fixture generates unsafe accesses`() = golden("memory", "memory_unsafe", TRACED.copy(byteArrayBaseOffset = 16L))

    @Test
    fun `calls fixture generates`() = golden("calls")

    @Test
    fun `bridged calls fixture generates`() {
        golden("bridges")
    }

    @Test
    fun `struct accessors fixture generates`() = golden("struct_accessors")

    @Test
    fun `gc fixture generates`() = golden("gc")

    @Test
    fun `gc fixture generates with a heap limit`() {
        golden("gc", "gc_limited", TRACED_WITH_HEAP_LIMIT)
    }

    @Test
    fun `gc constants fixture generates with a heap limit`() {
        golden("gc_constants", "gc_constants_limited", TRACED_WITH_HEAP_LIMIT)
    }

    @Test
    fun `gc constants fixture generates traps for constants larger than the heap limit`() {
        golden("gc_constants", "gc_constants_oversize", TRACED_WITH_TINY_HEAP_LIMIT)
    }

    @Test
    fun `reference flow fixture generates`() = golden("reference_flow")

    @Test
    fun `exception handling fixture generates`() = golden("eh")

    @Test
    fun `tail call fixture generates`() = golden("tail")

    @Test
    fun `wide arithmetic fixture generates`() = golden("wide")

    @Test
    fun `gc benchmark fixture generates`() = golden("bench_gc")

    @Test
    fun `benchmark fixture generates`() = golden("bench")

    @Test
    fun `a function with more registers than a method can have fails generation`() {
        val failure = assertFailsWith<LoweringFailed> { generate(decodeModule(fixture("limits"))) }

        assertEquals(mapOf(2 to "frame too large"), assertIs<CompileFailure.Functions>(failure.failure).reasons)
    }

    @Test
    fun `repeated accesses past the address space generate code that traps`() {
        val generated = generate(decodeModule(fixture("large_offset")))

        assertEquals(emptyList(), zeroOffsetBranches(generated.dex))
    }

    @Test
    fun `generation is deterministic`() {
        val module = decodeModule(fixture("bench_gc"))

        val first = generate(module)
        val second = generate(module)

        assertEquals(first.dex.size, second.dex.size)
        first.dex.indices.forEach { index -> assertContentEquals(first.dex[index], second.dex[index]) }
    }

    private fun golden(
        name: String,
        golden: String = name,
        options: DexOptions = TRACED,
    ) {
        val generated = generate(decodeModule(fixture(name)), options)

        assertEquals(emptyList(), zeroOffsetBranches(generated.dex), "branches the verifier rejects")
        assertGolden("$golden.smali", renderSmali(generated.dex))
    }
}
