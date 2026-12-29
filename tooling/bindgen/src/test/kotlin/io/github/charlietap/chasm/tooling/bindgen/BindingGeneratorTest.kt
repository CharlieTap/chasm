package io.github.charlietap.chasm.tooling.bindgen

import io.github.charlietap.chasm.fixture.chasm.embedding.exportDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.importDefinition
import io.github.charlietap.chasm.fixture.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.fixture.runtime.type.functionExternalType
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BindingGeneratorTest {

    @Test
    fun `generates the interface and its implementation`() {
        val files = BindingGenerator().generate(
            moduleInfo(),
            BindingOptions(interfaceName = "Game", packageName = "com.example"),
        )

        assertEquals(listOf("Game", "GameImpl"), files.map { file -> file.name })
    }

    @Test
    fun `an export that clashes with the exit code fails generation`() {

        val info = moduleInfo(
            imports = listOf(importDefinition(moduleName = "wasi_snapshot_preview1", entityName = "proc_exit")),
            exports = listOf(exportDefinition(name = "exit_code", type = functionExternalType())),
        )
        val options = BindingOptions(
            interfaceName = "Game",
            packageName = "com.example",
            wasi = WasiLinking.Automatic(generateExitCode = true),
        )

        val failure = assertFailsWith<IllegalArgumentException> {
            BindingGenerator().generate(info, options)
        }

        assertContains(failure.message.orEmpty(), "generateExitCode")
    }
}
