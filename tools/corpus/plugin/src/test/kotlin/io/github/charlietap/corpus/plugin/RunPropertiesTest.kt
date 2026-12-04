package io.github.charlietap.corpus.plugin

import io.github.charlietap.corpus.lib.DexInputKind
import org.gradle.kotlin.dsl.create
import org.gradle.testfixtures.ProjectBuilder
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RunPropertiesTest {

    @Test
    fun `dex input defaults to jar`() {

        val project = ProjectBuilder.builder().withProjectDir(createTempDirectory("run-properties").toFile()).build()
        val extension = project.extensions.create<WasmCorpusPluginExtension>("corpus")

        val properties = RunProperties(project.providers, extension, emptyList())

        assertEquals(DexInputKind.JAR, properties.dexInput.get())
        assertEquals(null, properties.requestedSettings.get().dexInput)
    }

    @Test
    fun `dex input is read from the property in any case`() {

        val directory = createTempDirectory("run-properties")
        directory.resolve("gradle.properties").writeText("wasmCorpus.dexInput=Fixed\n")
        val project = ProjectBuilder.builder().withProjectDir(directory.toFile()).build()
        val extension = project.extensions.create<WasmCorpusPluginExtension>("corpus")

        val properties = RunProperties(project.providers, extension, emptyList())

        assertEquals(DexInputKind.FIXED, properties.dexInput.get())
        assertEquals(DexInputKind.FIXED, properties.requestedSettings.get().dexInput)
    }

    @Test
    fun `an unknown dex input fails naming jar, memory and fixed`() {

        val directory = createTempDirectory("run-properties")
        directory.resolve("gradle.properties").writeText("wasmCorpus.dexInput=disk\n")
        val project = ProjectBuilder.builder().withProjectDir(directory.toFile()).build()
        val extension = project.extensions.create<WasmCorpusPluginExtension>("corpus")

        val properties = RunProperties(project.providers, extension, emptyList())
        val failure = assertFailsWith<IllegalArgumentException> { properties.dexInput.get() }

        assertEquals("Invalid wasmCorpus.dexInput value 'disk'. Expected one of: jar, memory, fixed", failure.message)
    }
}
