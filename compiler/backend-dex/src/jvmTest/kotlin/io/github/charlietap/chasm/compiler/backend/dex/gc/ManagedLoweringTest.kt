package io.github.charlietap.chasm.compiler.backend.dex.gc

import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.TRACED_WITH_HEAP_LIMIT
import io.github.charlietap.chasm.compiler.backend.dex.assertGolden
import io.github.charlietap.chasm.compiler.backend.dex.decodeModule
import io.github.charlietap.chasm.compiler.backend.dex.dex
import io.github.charlietap.chasm.compiler.backend.dex.fixture
import io.github.charlietap.chasm.compiler.backend.dex.generate
import io.github.charlietap.chasm.compiler.backend.dex.renderSmali
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManagedLoweringTest {

    private val smali = renderSmali(generate(decodeModule(fixture("storage")), DexOptions()).dex)

    @Test
    fun `struct new stores each lane`() {

        val method = method(STRUCT_NEW, "struct_new")

        assertTrue("new-instance v12, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/" in method)
        assertEquals(4, PUT_LANE.findAll(method).count())
    }

    @Test
    fun `struct get of an i64 field combines two lanes`() {

        val method = method(GET_I64, "get_i64")

        assertEquals(2, GET_INT_LANE.findAll(method).count())
        assertTrue("shl-long" in method && "or-long" in method)
    }

    @Test
    fun `struct get of an inherited field casts to the type's own class`() {

        val method = method(GET_INHERITED, "get_inherited")
        val cast = checkNotNull(CHECK_CAST.find(method)).groupValues[1]
        val owner = checkNotNull(GET_INT_LANE.find(method)).groupValues[1]

        assertTrue(cast != owner, "the cast names $cast and the lane is declared by $owner")
    }

    @Test
    fun `struct set of a packed field masks the value`() {
        assertTrue("and-int/lit16 v8, v8, 0xff" in method(SET_PACKED, "set_packed"))
    }

    @Test
    fun `a spilled field reads through the spill array`() {

        val method = method(GET_SPILLED, "get_spilled")

        assertTrue("->spilledInts:[I" in method && "aget v8, v11, v15" in method)
    }

    @Test
    fun `ref cast to a final type compares the RTT`() {

        val method = method(CAST_FINAL, "cast_final")

        assertTrue("->rtt:Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;" in method && "if-eq v11, v10" in method)
        assertTrue("->supertypes" !in method)
    }

    @Test
    fun `ref test at depth 2 compares the RTT itself, then checks the depth and the supertype`() {

        val method = method(TEST_DEPTH, "test_depth")

        assertTrue(method.indexOf("if-eq ") in 0 until method.indexOf("->depth:I"))
        assertTrue(method.indexOf("->depth:I") in 0 until method.indexOf("->supertypes"))
        assertTrue("const/4 v9, 0x2" in method)
    }

    @Test
    fun `array new wraps its storage with the RTT`() {
        assertTrue("I8Array;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;[B)V" in method(ARRAY_NEW, "array_new"))
    }

    @Test
    fun `a function testing one type twice caches its RTT`() {

        val method = method(TEST_TWICE, "test_twice")

        assertEquals(1, RTT_BINDING_LOAD.findAll(method).count())
    }

    @Test
    fun `a limited struct new debits the meter with no branch`() {

        val method = limitedMethod(STRUCT_NEW, "struct_new")

        assertTrue("->remaining:J" in method && "sub-long/2addr" in method)
        assertTrue("refillAllocation" !in method)
        assertTrue("if-" !in method)
    }

    @Test
    fun `a limited array new folds the limit into the length check`() {
        assertTrue("const v1, 0xffffe0" in limitedMethod(ARRAY_NEW, "array_new"))
    }

    @Test
    fun `a limited array new of an immediate length debits a constant with no branch`() {

        val method = limitedMethod(ARRAY_NEW_IMMEDIATE, "array_new_immediate")

        assertTrue("const-wide/16 v2, 0x30" in method && "sub-long/2addr" in method)
        assertTrue("if-" !in method)
    }

    @Test
    fun `an immediate array length past the limit lowers to a trap`() {

        val method = methodIn(storageSmali(TINY_HEAP), ARRAY_NEW_IMMEDIATE)

        assertTrue("guestHeapExhausted" in method)
        assertTrue("->remaining:J" !in method)
    }

    @Test
    fun `array length of a concrete array reads the length of its storage array`() {

        val method = methodIn(smali, ARRAY_LEN_TYPED)

        assertTrue("array-length" in method)
        assertTrue("ManagedArrays;->arrayLength" !in method)
    }

    @Test
    fun `array length of an abstract array reference asks the runtime`() {

        val method = methodIn(smali, ARRAY_LEN_ABSTRACT)

        assertTrue("array-length" !in method)
        assertTrue("ManagedArrays;->arrayLength" in method)
    }

    @Test
    fun `a module without a limit never touches the allocation meter`() {
        assertTrue("AllocationMeter" !in smali)
    }

    @Test
    fun `a struct larger than the limit lowers to a trap`() {

        val method = methodIn(storageSmali(TINY_HEAP), STRUCT_NEW)

        assertTrue("guestHeapExhausted" in method)
        assertTrue("->remaining:J" !in method)
    }

    private fun method(
        function: Int,
        name: String,
    ): String {

        val method = methodIn(smali, function)
        assertGolden("storage_$name.smali", method + "\n")

        return method
    }

    private fun limitedMethod(
        function: Int,
        name: String,
    ): String {

        val method = methodIn(storageSmali(TRACED_WITH_HEAP_LIMIT), function)
        assertGolden("storage_${name}_limited.smali", method + "\n")

        return method
    }

    private fun methodIn(
        source: String,
        function: Int,
    ): String {
        val start = source.indexOf(".method public static f$function(")
        return source.substring(start, source.indexOf(".end method", start) + ".end method".length)
    }

    private fun storageSmali(options: DexOptions): String {
        return renderSmali(generate(decodeModule(fixture("storage")), options).dex)
    }

    private companion object {
        const val STRUCT_NEW = 0
        const val GET_I64 = 1
        const val GET_INHERITED = 2
        const val SET_PACKED = 3
        const val GET_SPILLED = 4
        const val CAST_FINAL = 5
        const val TEST_DEPTH = 6
        const val ARRAY_NEW = 7
        const val TEST_TWICE = 8
        const val ARRAY_NEW_IMMEDIATE = 9
        const val ARRAY_LEN_TYPED = 10
        const val ARRAY_LEN_ABSTRACT = 11
        val PUT_LANE = Regex("iput(-object)? v\\d+, v12, L[^;]+;->[ir]\\d+")
        val GET_INT_LANE = Regex("iget v\\d+, v12, (L[^;]+;)->i\\d+:I")
        val CHECK_CAST = Regex("check-cast v\\d+, (L[^;]+;)")
        val RTT_BINDING_LOAD = Regex("iget-object v\\d+, v\\d+, Lchasm/dex/WasmModule\\\$Binding;->rtt\\d+:")
        val TINY_HEAP = DexOptions(runtime = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = Bytes(24)))))
    }
}
