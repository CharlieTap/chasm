package io.github.charlietap.chasm.compiled

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import io.github.charlietap.chasm.declarations.moduleInfo as declarationsModuleInfo

class ModuleInfoTest {

    @Test
    fun `module info contains the compiled module's imports and exports`() {

        val bytes = fixture("call_add")
        val config = ModuleConfig(decodedCustomSections = setOf(CustomSection.Name))
        val decoded = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        val validated = WasmModuleValidator(config, decoded).getOrThrow { error -> IllegalStateException(error.toString()) }
        val module = generate(bytes).compiledModule()

        val info = moduleInfo(module)

        assertEquals(declarationsModuleInfo(ModuleDeclarationsFactory(validated)), info)
        assertEquals(listOf("add" to "add"), info.imports.map { import -> import.moduleName to import.entityName })
        assertEquals(listOf("call_add", "tail_add"), info.exports.map { export -> export.name })
    }

    @Test
    fun `module info is empty for a module without imports or exports`() {

        val module = generate(byteArrayOf(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00)).compiledModule()

        val info = moduleInfo(module)

        assertEquals(ModuleInfo(emptyList(), emptyList()), info)
    }
}
