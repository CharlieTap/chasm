package io.github.charlietap.chasm.compiler.backend.module

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntryPlannerTest {

    private val module = module("entry_planner")

    @Test
    fun `referenced functions of a named type share buckets cut at the called type limit apart from their ancestors and the residual`() {

        val plan = plan(EntryLimits(EntryGrouping.CalledTypes, calledTypeGroup = 2, residualGroup = 3, referencedOnly = true))

        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4, 6, 7), listOf(5), listOf(8)), members(plan))
    }

    @Test
    fun `an equal type declared twice shares the named type's bucket and an equal signature in another recursion group does not`() {

        val plan = plan(EntryLimits(EntryGrouping.CalledTypes, calledTypeGroup = 8, residualGroup = 8, referencedOnly = true))

        assertEquals(listOf(0, 1, 2, NAMED_AGAIN), plan.group(FunctionIndex(0)).members.toList())
        assertEquals(listOf(SIGNATURE_IN_ANOTHER_GROUP, OTHER, UNREFERENCED), plan.group(FunctionIndex(SIGNATURE_IN_ANOTHER_GROUP)).members.toList())
    }

    @Test
    fun `a function no declaration or code references stays in the residual bucket only while the referenced filter applies`() {

        val filtered = plan(EntryLimits(EntryGrouping.CalledTypes, calledTypeGroup = 8, residualGroup = 8, referencedOnly = true))
        val unfiltered = plan(EntryLimits(EntryGrouping.CalledTypes, calledTypeGroup = 8, residualGroup = 8, referencedOnly = false))

        assertEquals(listOf(SIGNATURE_IN_ANOTHER_GROUP, OTHER, UNREFERENCED), filtered.group(FunctionIndex(UNREFERENCED)).members.toList())
        assertTrue(UNREFERENCED in unfiltered.group(FunctionIndex(0)).members)
    }

    @Test
    fun `shape grouping puts every function of a shape in the residual buckets`() {

        val plan = plan(EntryLimits(EntryGrouping.Shape, calledTypeGroup = 0, residualGroup = 3, referencedOnly = false))

        assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7), listOf(8)), members(plan))
    }

    @Test
    fun `a group takes the signature of its shape and members know their group and place`() {

        val plan = plan(EntryLimits(EntryGrouping.CalledTypes, calledTypeGroup = 2, residualGroup = 3, referencedOnly = true))

        assertTrue(plan.group(FunctionIndex(ANCESTOR)).signature.exists)
        assertFalse(plan.group(FunctionIndex(CALLER)).signature.exists)
        assertEquals(1, plan.group(FunctionIndex(NAMED_AGAIN)).number)
        assertEquals(1, plan.id(FunctionIndex(NAMED_AGAIN)))
    }

    private fun plan(limits: EntryLimits): EntryPlan {

        val spaces = ModuleIndexSpaces(module)
        val referenceTests = ReferenceTests(module.types)
        val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
        val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
        val types = TypePlanner(STORAGE_FAMILY, ArtifactTarget.HOTSPOT).plan(module, ModuleDeclarationsFactory(module), spaces, referenceTests)
        val signatures = SignaturePlanner(GeneratedClassNames("chasm/plan/WasmModule"), OBJECT_TYPE).plan(spaces, summaries)

        return EntryPlanner(limits, OBJECT_TYPE).plan(types, code, summaries, signatures)
    }

    private fun members(plan: EntryPlan): List<List<Int>> {
        return plan.groups.map { group -> group.members.toList() }
    }

    private fun module(name: String): Module {

        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }

        return WasmModuleValidator(config, decoded).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val NAMED_AGAIN = 3
        const val SIGNATURE_IN_ANOTHER_GROUP = 4
        const val ANCESTOR = 5
        const val OTHER = 6
        const val UNREFERENCED = 7
        const val CALLER = 8
    }
}
