package io.github.charlietap.chasm.compiler.backend.module

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TypePlannerTest {

    @Test
    fun `the declaration calls name each recursion group by the plan's RTT key`() {

        val module = module("type_plan")
        val plan = plan(module)
        val groups = module.definedTypes.map { type -> type.recursiveType }.distinct()
        val keys = plan.declarations.calls.filter { call -> call.methodName == "groupKey" }.map { call -> call.arguments[1] }

        assertEquals(groups.map(plan.rttKeys::groupKey), keys)
    }

    @Test
    fun `the declarations hold the bytes of the data segments`() {

        val plan = plan(module("type_plan"))

        assertContentEquals("type plan".encodeToByteArray(), plan.declarations.data)
    }

    @Test
    fun `a module without data segments plans no data`() {

        val plan = plan(module("rtt_keys"))

        assertNull(plan.declarations.data)
    }

    @Test
    fun `the constants record a global initialised by an allocation`() {

        val plan = plan(module("type_plan"))

        assertEquals(listOf(MADE_GLOBAL), plan.constants.globals)
    }

    private fun plan(module: Module): TypePlan {
        return TypePlanner(STORAGE_FAMILY, ArtifactTarget.ART, DeclarationPlanner()).plan(
            module = module,
            moduleDeclarations = ModuleDeclarationsFactory(module),
            spaces = ModuleIndexSpaces(module),
            referenceTests = ReferenceTests(module.definedTypes),
        )
    }

    private fun module(name: String): Module {

        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }

        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        const val MADE_GLOBAL = 0
    }
}
