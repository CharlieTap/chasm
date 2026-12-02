package io.github.charlietap.chasm.compiler.backend.analysis

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionForms
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals

class BoundsChecksTest {

    private val skipped: List<List<Boolean>> = module("bounds").let { module ->
        val declarations = ModuleIndexSpaces(module)
        ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }.functions.map { function ->
            val redundant = function.redundantBoundsChecks(instructionTable(InstructionForms(function, declarations)))
            function.instructions.indices.filter { function.instructions[it] is MemoryInstruction }.map { redundant[it] }
        }
    }

    @Test
    fun `a copy whose value never reaches an address is not tracked`() {

        val module = module("bounds")
        val declarations = ModuleIndexSpaces(module)
        val function = ModuleCompiler(module).getOrThrow { IllegalStateException(it.toString()) }.functions[UNTRACKED_COPIES]
        val index = BoundsCheckIndex(function, instructionTable(InstructionForms(function, declarations)), 1, BoundsCheckStorage())

        assertEquals(1, index.trackedCount)
    }

    @Test
    fun `packing keeps the high half intact for a low half with the sign bit set`() {

        val packed = pack(7, Int.MIN_VALUE)

        assertEquals(7, high(packed))
        assertEquals(Int.MIN_VALUE, low(packed))
        assertEquals(7, high(pack(7, -1)))
    }

    @Test
    fun `a load reaching no further than an earlier one from the same address is not checked again`() {
        assertEquals(listOf(false, true), skipped[0])
    }

    @Test
    fun `a load reaching further than an earlier one is checked`() {
        assertEquals(listOf(false, false), skipped[1])
    }

    @Test
    fun `a load from an address written since the earlier one is checked`() {
        assertEquals(listOf(false, false), skipped[2])
    }

    @Test
    fun `a load control can reach without passing the earlier one is checked`() {
        assertEquals(listOf(false, false), skipped[3])
    }

    @Test
    fun `a load every path to which checked as far is not checked again`() {
        assertEquals(listOf(false, false, true), skipped[4])
    }

    @Test
    fun `a load in a loop covered by one before it is not checked again`() {
        assertEquals(listOf(false, true), skipped[5])
    }

    @Test
    fun `a load from a copy of a checked address is not checked again`() {
        assertEquals(listOf(false, true), skipped[6])
    }

    @Test
    fun `a load in a loop another loop crosses is checked`() {
        assertEquals(listOf(false, false), skipped[7])
    }

    @Test
    fun `a load at a handler entry is checked again`() {
        assertEquals(listOf(false, false), skipped[8])
    }

    @Test
    fun `a loop writing fewer addresses than are checked keeps only the unwritten ones`() {
        assertEquals(listOf(false, false, true, false), skipped[9])
    }

    @Test
    fun `a loop writing more addresses than are checked keeps only the unwritten ones`() {
        assertEquals(listOf(false, false, true, false, false, false), skipped[10])
    }

    @Test
    fun `a load from a memory other than the first is always checked`() {
        assertEquals(listOf(false, false), skipped[11])
    }

    @Test
    fun `a load in a loop is checked when the path to a later back edge writes its address`() {
        assertEquals(listOf(false, false), skipped[12])
    }

    private fun module(
        name: String,
    ): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { it.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { IllegalStateException(it.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { IllegalStateException(it.toString()) }
    }

    private companion object {
        const val UNTRACKED_COPIES = 13
    }
}
