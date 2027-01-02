package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.MemoryAccess
import io.github.charlietap.chasm.embedding.error.Trap
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.error.WasmFrame
import io.github.charlietap.chasm.embedding.error.WasmStackTrace
import io.github.charlietap.chasm.embedding.error.WasmTrapException
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.HostFunctionException
import io.github.charlietap.chasm.integration.EXCLUSIONS
import io.github.charlietap.chasm.integration.INTERPRETER
import io.github.charlietap.chasm.integration.TestRunner
import io.github.charlietap.chasm.integration.TestScope
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.integration.trapOf
import io.github.charlietap.chasm.runtime.error.InvocationError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrapDiagnosticsTest {

    @Test
    fun `a trap without diagnostics carries its reason but no stack trace`() = integrationTest(FIXTURE) {
        val runner = fixture(RuntimeConfig())

        val trap = trapOf(runner, "load_out_of_bounds", i32(65534))

        assertEquals(TrapReason.MEMORY_OUT_OF_BOUNDS, trap.reason, engine.name())
        assertEquals(InvocationError.MemoryOperationOutOfBounds.toString(), trap.message, engine.name())
        assertNull(trap.stackTrace, engine.name())
        val exception = assertFailsWith<WasmTrapException>(engine.name()) {
            runner.invoke("load_out_of_bounds", listOf(i32(65534))).expect("load")
        }
        assertEquals("load: memory out of bounds", exception.message, engine.name())
    }

    @Test
    fun `a trap with diagnostics keeps the same message`() = integrationTest(FIXTURE) {
        val trap = trapOf(fixture(DIAGNOSTICS), "load_out_of_bounds", i32(65534))

        assertEquals(InvocationError.MemoryOperationOutOfBounds.toString(), trap.message, engine.name())
        assertNotNull(trap.stackTrace, engine.name())
    }

    @Test
    fun `nested calls report every frame with names and offsets`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "nested_unreachable")

        assertEquals(TrapReason.UNREACHABLE, trap.reason, engine.name())
        assertEquals(
            listOf(
                frame(1, "leaf", 0x14f),
                frame(2, "middle", 0x153),
                frame(3, "nested_unreachable", 0x158),
            ),
            trap.frames(),
            engine.name(),
        )
        assertTrue(trap.requiredStackTrace().complete, engine.name())
        assertEquals(0, trap.requiredStackTrace().omittedFrames, engine.name())
    }

    @Test
    fun `a single result call site is attributed to its call`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "divide_by_zero")

        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, trap.reason, engine.name())
        assertEquals(listOf(frame(4, "divide", 0x161), frame(5, "divide_by_zero", 0x16b)), trap.frames(), engine.name())
    }

    @Test
    fun `an out of bounds load reports its address width and memory size`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "load_out_of_bounds", i32(65534))

        assertEquals(TrapReason.MEMORY_OUT_OF_BOUNDS, trap.reason, engine.name())
        assertEquals(listOf(frame(6, "load", 0x176), frame(7, "load_out_of_bounds", 0x17e)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 65538, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an out of bounds load after a call reports its address`() = integrationTest("trap_diagnostics_after_call") {
        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_after_call", i32(65532))

        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 65535, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an out of bounds store reports its address and width`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "store_out_of_bounds", i32(65535))

        assertEquals(listOf(frame(8, "store_out_of_bounds", 0x187)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65537, width = 2),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `a negative address is reported as an unsigned address`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "load_out_of_bounds", i32(-8))

        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 0xFFFF_FFF8L + 4, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an out of bounds load from a constant address reports that address`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "load_immediate")

        assertEquals(listOf(frame(9, "load_immediate", 0x191)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 70000, width = 8),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `bulk memory failures report the failing range`() = integrationTest(FIXTURE) {
        val runner = fixture(DIAGNOSTICS)

        val fill = tracedTrap(runner, "fill_out_of_bounds", i32(65000), i32(1000))
        val copy = tracedTrap(runner, "copy_out_of_bounds", i32(0), i32(65530), i32(100))

        assertEquals(listOf(frame(10, "fill_out_of_bounds", 0x19d)), fill.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.FILL, address = 65000, width = 1000),
            fill.memoryAccess.describe(),
            engine.name(),
        )
        assertEquals(listOf(frame(11, "copy_out_of_bounds", 0x1a9)), copy.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.COPY, address = 65530, width = 100),
            copy.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `a constant address with a folded offset reports the effective address`() = integrationTest(MEMORY_FIXTURE) {
        val runner = fixture(DIAGNOSTICS, imports = false)

        val load = tracedTrap(runner, "load_constant_offset")
        val store = tracedTrap(runner, "store_constant_offset")

        assertEquals(listOf(WasmFrame("memory_fixture", 0, "load_constant_offset", 0x99)), load.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 65538, width = 4),
            load.memoryAccess.describe(),
            engine.name(),
        )
        assertEquals(listOf(WasmFrame("memory_fixture", 1, "store_constant_offset", 0xa5)), store.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65538, width = 4),
            store.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `every load and store width at a dynamic address reports its access`() = integrationTest("trap_diagnostics_access") {

        val runner = fixture(DIAGNOSTICS, imports = false)
        val accesses = listOf(
            Triple("load8_s", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 1), WasmFrame("access_fixture", 0, "load8_s", 0x129)),
            Triple("load8_u", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 1), WasmFrame("access_fixture", 1, "load8_u", 0x131)),
            Triple("load16_s", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 2), WasmFrame("access_fixture", 2, "load16_s", 0x139)),
            Triple("load16_u", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 2), WasmFrame("access_fixture", 3, "load16_u", 0x141)),
            Triple("load32", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 4), WasmFrame("access_fixture", 4, "load32", 0x149)),
            Triple("load64", MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 8), WasmFrame("access_fixture", 5, "load64", 0x151)),
            Triple("store8", MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65536, width = 1), WasmFrame("access_fixture", 6, "store8", 0x15b)),
            Triple("store16", MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65536, width = 2), WasmFrame("access_fixture", 7, "store16", 0x165)),
            Triple("store32", MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65536, width = 4), WasmFrame("access_fixture", 8, "store32", 0x16f)),
            Triple("store64", MemoryAccessOf(MemoryAccess.Kind.WRITE, address = 65536, width = 8), WasmFrame("access_fixture", 9, "store64", 0x179)),
        )

        accesses.forEach { (name, access, frame) ->

            val trap = tracedTrap(runner, name, i32(65533))

            assertEquals(TrapReason.MEMORY_OUT_OF_BOUNDS, trap.reason, "${engine.name()} $name")
            assertEquals(listOf(frame), trap.frames(), "${engine.name()} $name")
            assertEquals(access, trap.memoryAccess.describe(), "${engine.name()} $name")
        }
    }

    @Test
    fun `an immediate address reports the address with its offset`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_immediate")

        assertEquals(listOf(WasmFrame("access_fixture", 10, "load_immediate", 0x183)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 65535, width = 2),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an immediate address whose offset passes four gigabytes reports the full address`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_immediate_beyond_range")

        assertEquals(listOf(WasmFrame("access_fixture", 11, "load_immediate_beyond_range", 0x18b)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 0x1_0000_0010L, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an offset with the high bit set reports the address with its offset`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_high_offset", i32(16))

        assertEquals(listOf(WasmFrame("access_fixture", 12, "load_high_offset", 0x193)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 0x8000_0010L, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an address and offset that together pass two gigabytes report their sum`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_offset", i32(0x7FFF_FFF0))

        assertEquals(listOf(WasmFrame("access_fixture", 13, "load_offset", 0x19f)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 0x8000_0010L, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an access to the second memory reports that memory and its size`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "load_second_memory", i32(131070))

        assertEquals(listOf(WasmFrame("access_fixture", 14, "load_second_memory", 0x1a7)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, memoryIndex = 1, address = 131073, width = 4, memorySize = 2 * PAGE_SIZE),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `a checked access beside a proven one reports the checked access`() = integrationTest("trap_diagnostics_access") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "proven_beside_checked", i32(0), i32(65536))

        assertEquals(listOf(WasmFrame("access_fixture", 15, "proven_beside_checked", 0x1bb)), trap.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 65536, width = 4),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `one memory imported twice reports the index the instruction used`() = integrationTest("trap_diagnostics_access_alias") {

        val runner = runner(config = DIAGNOSTICS) { store ->
            val memory = memory(store, memoryType(i32AddressType(), limits(1u)))
            listOf(Import("env", "memory", memory), Import("env", "memory", memory))
        }

        val first = tracedTrap(runner, "load_first", i32(65534))
        val second = tracedTrap(runner, "load_second", i32(65534))

        assertEquals(listOf(WasmFrame("alias_fixture", 0, "load_first", 0x59)), first.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, memoryIndex = 0, address = 65537, width = 4),
            first.memoryAccess.describe(),
            engine.name(),
        )
        assertEquals(listOf(WasmFrame("alias_fixture", 1, "load_second", 0x61)), second.frames(), engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, memoryIndex = 1, address = 65537, width = 4),
            second.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `an access that fails in a module other than the one entered reports the memory of that module`() = integrationTest("trap_diagnostics_access_caller") {

        val owner = runner(config = DIAGNOSTICS, script = "trap_diagnostics_access_owner")
        val load = assertNotNull(owner.exports().expect("owner exports").function("load"), engine.name())
        val caller = join(owner, script, listOf(Import("owner", "load", load)))

        val trap = tracedTrap(caller, "call_load", i32(131070))

        assertEquals(
            listOf(
                WasmFrame("access_owner", 0, "load", 0x2a),
                WasmFrame("access_caller", 1, "call_load", 0x3f),
            ),
            trap.frames(),
            engine.name(),
        )
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.READ, address = 131073, width = 4, memorySize = 2 * PAGE_SIZE),
            trap.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `memory init reports its destination only when the destination is out of bounds`() = integrationTest(MEMORY_FIXTURE) {
        val runner = fixture(DIAGNOSTICS, imports = false)

        val source = tracedTrap(runner, "init_source_out_of_bounds")
        val destination = tracedTrap(runner, "init_destination_out_of_bounds")

        assertEquals(0xb1, source.frames().single().wasmOffset, engine.name())
        assertNull(source.memoryAccess, engine.name())
        assertEquals(0xc0, destination.frames().single().wasmOffset, engine.name())
        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.INIT, address = 65536, width = 1),
            destination.memoryAccess.describe(),
            engine.name(),
        )
    }

    @Test
    fun `memory init reads the segment length at the time of the trap`() = integrationTest(DROPPED_SEGMENT_FIXTURE) {
        val beforeDrop = tracedTrap(fixture(DIAGNOSTICS, imports = false), "init_before_drop")
        val afterDrop = tracedTrap(fixture(DIAGNOSTICS, imports = false), "init_after_drop")

        assertEquals(
            MemoryAccessOf(MemoryAccess.Kind.INIT, address = 65536, width = 1),
            beforeDrop.memoryAccess.describe(),
            engine.name(),
        )
        assertNull(afterDrop.memoryAccess, engine.name())
    }

    @Test
    fun `a failing host function is reported at its call site`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "call_host")

        assertEquals(TrapReason.HOST_FUNCTION_FAILURE, trap.reason, engine.name())
        assertEquals(listOf(frame(12, "call_host", 0x1b0)), trap.frames(), engine.name())
    }

    @Test
    fun `a trap in a call a host function makes back into the module reports the frames of that call`() = integrationTest(FIXTURE) {
        lateinit var runner: TestRunner
        var inner: ChasmResult<*, *>? = null
        val hostFunction = HostFunction { _, _ ->
            inner = runner.invoke("nested_unreachable")
            throw HostFunctionException("host failed")
        }
        runner = runner(config = DIAGNOSTICS) { store -> listOf(Import("env", "host_fail", function(store, functionType(), hostFunction))) }

        val outer = tracedTrap(runner, "call_host")

        assertEquals(listOf(frame(12, "call_host", 0x1b0)), outer.frames(), engine.name())
        val innerTrap = trapOf(assertNotNull(inner, engine.name()), engine.name())
        assertEquals(
            listOf(
                frame(1, "leaf", 0x14f),
                frame(2, "middle", 0x153),
                frame(3, "nested_unreachable", 0x158),
            ),
            innerTrap.frames(),
            engine.name(),
        )
    }

    @Test
    fun `an indirect call type mismatch is reported at the indirect call`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "indirect_mismatch")

        assertEquals(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, trap.reason, engine.name())
        assertEquals(listOf(frame(13, "indirect_mismatch", 0x1b7)), trap.frames(), engine.name())
    }

    @Test
    fun `a trap in a function called through a closed table reports the callee and the indirect call`() = integrationTest("trap_diagnostics_devirtualised") {

        val runner = fixture(DIAGNOSTICS, imports = false)

        val direct = tracedTrap(runner, "dispatch", i32(0), i32(0))
        val fallback = tracedTrap(runner, "dispatch", i32(1), i32(0))

        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, direct.reason, engine.name())
        assertEquals(
            listOf(
                WasmFrame("devirtualised_fixture", 0, "divide", 0x75),
                WasmFrame("devirtualised_fixture", 3, "dispatch", 0x8a),
            ),
            direct.frames(),
            engine.name(),
        )
        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, fallback.reason, engine.name())
        assertEquals(
            listOf(
                WasmFrame("devirtualised_fixture", 1, "divide_same", 0x7d),
                WasmFrame("devirtualised_fixture", 3, "dispatch", 0x8a),
            ),
            fallback.frames(),
            engine.name(),
        )
    }

    @Test
    fun `a null or mismatched element of a closed table traps as an indirect call at that call`() = integrationTest("trap_diagnostics_devirtualised") {

        val runner = fixture(DIAGNOSTICS, imports = false)

        val mismatched = tracedTrap(runner, "dispatch", i32(2), i32(1))
        val missing = tracedTrap(runner, "dispatch", i32(3), i32(1))
        val openMismatched = tracedTrap(runner, "dispatch_open", i32(2), i32(1))
        val openMissing = tracedTrap(runner, "dispatch_open", i32(3), i32(1))

        assertEquals(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, mismatched.reason, engine.name())
        assertEquals(openMismatched.reason, mismatched.reason, engine.name())
        assertEquals(listOf(WasmFrame("devirtualised_fixture", 3, "dispatch", 0x8a)), mismatched.frames(), engine.name())
        assertEquals(openMissing.reason, missing.reason, engine.name())
        assertEquals(listOf(WasmFrame("devirtualised_fixture", 3, "dispatch", 0x8a)), missing.frames(), engine.name())
        assertEquals(listOf(WasmFrame("devirtualised_fixture", 4, "dispatch_open", 0x94)), openMissing.frames(), engine.name())
    }

    @Test
    fun `a deep trace keeps both ends and counts the omitted frames`() = integrationTest(DEEP_TRACE_FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "deep", i32(1000))
        val frames = trap.frames()

        // 1,001 recursive activations plus the exported entry point.
        assertEquals(128, frames.size, engine.name())
        assertEquals(1002 - 128, trap.requiredStackTrace().omittedFrames, engine.name())
        assertEquals(WasmFrame("deep_trace_fixture", 0, "recurse", 0x28), frames.first(), engine.name())
        assertEquals(WasmFrame("deep_trace_fixture", 0, "recurse", 0x2f), frames[1], engine.name())
        assertEquals(WasmFrame("deep_trace_fixture", 1, "deep", 0x36), frames.last(), engine.name())
        assertTrue(trap.requiredStackTrace().complete, engine.name())
        assertTrue(trap.toString().contains("... 874 frames omitted ..."), engine.name())
    }

    @Test
    fun `a function that tail called away is absent from the trace`() = integrationTest(FIXTURE) {
        val trap = tracedTrap(fixture(DIAGNOSTICS), "tail")

        assertEquals(listOf(frame(16, "tail_target", 0x1d5), frame(18, "tail", 0x1de)), trap.frames(), engine.name())
    }

    @Test
    fun `a fused instruction with several trap sites reports the part that trapped`() = integrationTest(FIXTURE) {

        val trap = tracedTrap(fixture(DIAGNOSTICS), "chained_struct_get")

        assertEquals(listOf(WasmFrame("trap_fixture", 19, "chained_struct_get", 0x1ec)), trap.frames(), engine.name())
    }

    @Test
    fun `a trap after more than 65535 compiled instructions in one function reports its offset`() = integrationTest("trap_diagnostics_long_method") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "long_method", i32(0))

        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("long_method_fixture", 0, "long_method", 0x305a2)), trap.frames(), engine.name())
    }

    @Test
    fun `a caller whose only trap site is a call is reported at that call`() = integrationTest("trap_diagnostics_sites") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "call_only")

        assertEquals(
            listOf(
                WasmFrame("sites_fixture", 0, "callee", 0x5d),
                WasmFrame("sites_fixture", 1, "call_only", 0x61),
            ),
            trap.frames(),
            engine.name(),
        )
    }

    @Test
    fun `a fault reached through a branch table is reported at the faulting instruction`() = integrationTest("trap_diagnostics_sites") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "branch_table", i32(1))

        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("sites_fixture", 2, "branch_table", 0x7c)), trap.frames(), engine.name())
    }

    @Test
    fun `a trap after catching a guest exception that passed through another handler is reported at the trap`() = integrationTest("trap_diagnostics_sites") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "catch_then_trap", i32(0))

        assertEquals(TrapReason.UNREACHABLE, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("sites_fixture", 5, "catch_then_trap", 0xae)), trap.frames(), engine.name())
    }

    @Test
    fun `a chained struct get with a null outer reference is reported at the first get`() = integrationTest(
        "trap_diagnostics_fused",
        EXCLUSIONS,
    ) {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "outer_null")

        assertEquals(TrapReason.NULL_REFERENCE, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("fused_fixture", 0, "outer_null", 0x5f)), trap.frames(), engine.name())
    }

    @Test
    fun `a chained struct get with a null inner reference is reported at the second get`() = integrationTest(
        "trap_diagnostics_fused",
        EXCLUSIONS,
    ) {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "inner_null")

        assertEquals(TrapReason.NULL_REFERENCE, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("fused_fixture", 1, "inner_null", 0x7a)), trap.frames(), engine.name())
    }

    @Test
    fun `a cast and struct get whose cast fails is reported at the cast`() = integrationTest("trap_diagnostics_fused") {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "cast_fails")

        assertEquals(TrapReason.CAST_FAILURE, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("fused_fixture", 2, "cast_fails", 0x8b)), trap.frames(), engine.name())
    }

    @Test
    fun `a cast and struct get of a null reference is reported at the struct get`() = integrationTest(
        "trap_diagnostics_fused",
        EXCLUSIONS,
    ) {

        val trap = tracedTrap(fixture(DIAGNOSTICS, imports = false), "cast_null")

        assertEquals(TrapReason.NULL_REFERENCE, trap.reason, engine.name())
        assertEquals(listOf(WasmFrame("fused_fixture", 3, "cast_null", 0x9c)), trap.frames(), engine.name())
    }

    @Test
    fun `expect throws a trap exception carrying the report`() = integrationTest(FIXTURE) {
        val runner = fixture(DIAGNOSTICS)

        val exception = assertFailsWith<WasmTrapException>(engine.name()) {
            runner.invoke("nested_unreachable").expect("call failed")
        }

        assertIs<IllegalStateException>(exception, engine.name())
        assertEquals(
            """
            call failed: unreachable executed
              at leaf (func[1]) wasm offset 0x0014f
              at middle (func[2]) wasm offset 0x00153
              at nested_unreachable (func[3]) wasm offset 0x00158
            """.trimIndent(),
            exception.message,
            engine.name(),
        )
        assertEquals(TrapReason.UNREACHABLE, exception.trap.reason, engine.name())
    }

    @Test
    fun `a trap in a start function is reported by instantiation`() = integrationTest(START_FIXTURE) {
        val result = runner(config = DIAGNOSTICS).invoke("start")

        val trap = trapOf(result, engine.name())
        assertEquals(TrapReason.UNREACHABLE, trap.reason, engine.name())
        assertEquals(
            listOf(
                WasmFrame("start_fixture", 0, "boom", 0x1b),
                WasmFrame("start_fixture", 1, "start", 0x1f),
            ),
            trap.frames(),
            engine.name(),
        )
    }

    @Test
    fun `an imported start function is not attributed to the module being instantiated`() = integrationTest(START_IMPORT_FIXTURE) {
        val owner = runner(config = DIAGNOSTICS, script = START_OWNER_FIXTURE)
        val boom = assertNotNull(owner.exports().expect("owner exports").function("boom"), engine.name())

        val result = join(owner, script, listOf(Import("owner", "boom", boom))).invoke("not_executed")

        val trap = trapOf(result, engine.name())
        assertEquals(listOf(WasmFrame("owner", 0, "boom", 0x21)), trap.frames(), engine.name())
    }

    @Test
    fun `a traced compiled module joined to an untraced store reports its own frames`() = integrationTest(START_IMPORT_FIXTURE, COMPILED_ONLY) {
        val owner = runner(script = START_OWNER_FIXTURE)
        val boom = assertNotNull(owner.exports().expect("owner exports").function("boom"), engine.name())

        val result = join(owner, script, listOf(Import("owner", "boom", boom)), DIAGNOSTICS).invoke("not_executed")

        val trap = trapOf(result, engine.name())
        assertEquals(listOf(WasmFrame(null, 0, "boom", null)), trap.frames(), engine.name())
    }

    @Test
    fun `an untraced compiled module joined to a traced store reports no frames`() = integrationTest(START_IMPORT_FIXTURE, COMPILED_ONLY) {
        val owner = runner(config = DIAGNOSTICS, script = START_OWNER_FIXTURE)
        val boom = assertNotNull(owner.exports().expect("owner exports").function("boom"), engine.name())

        val result = join(owner, script, listOf(Import("owner", "boom", boom)), RuntimeConfig()).invoke("not_executed")

        val trap = trapOf(result, engine.name())
        assertNull(trap.stackTrace, engine.name())
    }

    @Test
    fun `stack traces are a store setting`() = integrationTest(FIXTURE) {
        val runner = fixture(RuntimeConfig(stacktraces = true))

        val trap = tracedTrap(runner, "nested_unreachable")

        assertEquals(
            listOf(
                frame(1, "leaf", 0x14f),
                frame(2, "middle", 0x153),
                frame(3, "nested_unreachable", 0x158),
            ),
            trap.frames(),
            engine.name(),
        )
    }

    @Test
    fun `an instance keeps running after a reported trap`() = integrationTest(FIXTURE) {
        val runner = fixture(DIAGNOSTICS)
        tracedTrap(runner, "load_out_of_bounds", i32(65534))

        val result = runner.invoke("load_out_of_bounds", listOf(i32(0)))

        assertEquals(ChasmResult.Success(listOf<ExecutionValue>(NumberValue.I32(0))), result, engine.name())
    }

    private suspend fun TestScope.fixture(
        config: RuntimeConfig,
        imports: Boolean = true,
    ): TestRunner {

        val hostFunction = HostFunction { _, _ -> throw HostFunctionException("host failed") }

        return runner(config = config) { store ->
            if (imports) {
                listOf(Import("env", "host_fail", function(store, functionType(), hostFunction)))
            } else {
                emptyList()
            }
        }
    }

    private fun TestScope.trapOf(
        runner: TestRunner,
        name: String,
        vararg args: ExecutionValue,
    ): Trap {
        return trapOf(runner.invoke(name, args.toList()), engine.name())
    }

    private fun TestScope.tracedTrap(
        runner: TestRunner,
        name: String,
        vararg args: ExecutionValue,
    ): Trap {

        val trap = trapOf(runner, name, *args)
        assertNotNull(trap.stackTrace, engine.name())

        return trap
    }

    private fun Trap.requiredStackTrace(): WasmStackTrace {
        return assertNotNull(stackTrace)
    }

    private fun Trap.frames(): List<WasmFrame> {
        return requiredStackTrace().frames
    }

    private data class MemoryAccessOf(
        val kind: MemoryAccess.Kind,
        val memoryIndex: Int = 0,
        val address: Long,
        val width: Long,
        val memorySize: Long = PAGE_SIZE,
    )

    private fun MemoryAccess?.describe(): MemoryAccessOf? = this?.let { access ->
        MemoryAccessOf(access.kind, access.memoryIndex, access.address, access.width, access.memorySize)
    }

    private fun frame(functionIndex: Int, name: String, offset: Int) =
        WasmFrame("trap_fixture", functionIndex, name, offset)

    private fun i32(value: Int) = NumberValue.I32(value)

    private companion object {
        const val FIXTURE = "trap_diagnostics"
        const val MEMORY_FIXTURE = "trap_diagnostics_memory"
        const val DROPPED_SEGMENT_FIXTURE = "trap_diagnostics_dropped_segment"
        const val DEEP_TRACE_FIXTURE = "trap_diagnostics_deep_trace"
        const val START_FIXTURE = "trap_diagnostics_start"
        const val START_OWNER_FIXTURE = "trap_diagnostics_start_owner"
        const val START_IMPORT_FIXTURE = "trap_diagnostics_start_import"
        const val PAGE_SIZE = 65536L
        val DIAGNOSTICS = RuntimeConfig(stacktraces = true)
        val COMPILED_ONLY = EXCLUSIONS + mapOf(INTERPRETER to setOf(START_IMPORT_FIXTURE))
    }
}
