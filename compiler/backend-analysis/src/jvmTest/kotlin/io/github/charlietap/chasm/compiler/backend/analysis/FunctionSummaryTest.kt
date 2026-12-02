package io.github.charlietap.chasm.compiler.backend.analysis

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FunctionSummaryTest {

    private val module = module("function_summary")

    private val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }

    private val summarizer = FunctionSummarizer(ModuleIndexSpaces(module), ReferenceTests(module.definedTypes))

    @Test
    fun `a callee called twice is listed once`() {

        val summary = summarizer.summarize(code.functions[TWICE])

        assertEquals(listOf(CALLEE), summary.callees.toList())
    }

    @Test
    fun `a self tail call outside any try region is not bridged`() {

        val summary = summarizer.summarize(code.functions[LOOP])

        assertTrue(summary.effects.requestsTailCall)
        assertEquals(emptyList(), summary.bridged.toList())
    }

    @Test
    fun `a self tail call inside a try region is bridged`() {

        val summary = summarizer.summarize(code.functions[GUARDED])

        assertEquals(listOf(GUARDED), summary.bridged.toList())
        assertTrue(summary.effects.usesExceptions)
    }

    @Test
    fun `the resource census counts globals, tables, memories and runtime types in first use order`() {

        val census = summarizer.summarize(code.functions[RESOURCES]).resources
        val counted = census.keys.indices.associate { index -> census.key(index).resource() to census.counts[index] }

        assertEquals(
            listOf<Resource>(Resource.Global(0), Resource.ReferenceTable(0), Resource.Rtt(0), Resource.Memory(0)),
            census.keys.map { key -> ResourceKey(key).resource() },
        )
        assertEquals(mapOf(Resource.Global(0) to 3, Resource.ReferenceTable(0) to 2, Resource.Rtt(0) to 3, Resource.Memory(0) to 2), counted)
    }

    @Test
    fun `a resource key converts back to its resource`() {

        val resources = listOf(Resource.Global(3), Resource.ReferenceGlobal(1), Resource.ReferenceTable(2), Resource.Memory(0), Resource.Rtt(7))

        resources.forEach { resource -> assertEquals(resource, resource.key().resource()) }
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val CALLEE = 0
        const val TWICE = 1
        const val LOOP = 2
        const val GUARDED = 3
        const val RESOURCES = 4
    }
}
