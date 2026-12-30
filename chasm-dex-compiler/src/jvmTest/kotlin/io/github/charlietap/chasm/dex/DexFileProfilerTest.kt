package io.github.charlietap.chasm.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import io.github.charlietap.chasm.compiler.driver.StagedFile
import io.github.charlietap.chasm.embedding.shapes.expect
import kotlinx.coroutines.test.runTest
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DexFileProfilerTest {

    @Test
    fun `a profile lists the classes each DEX file defines and only its methods that have code`() = runTest {

        val output = DexOutput.memory()
        compile(module("declarations"), output, CompileConfig("test.profiler.Module")).expect("compiles")
        val files = output.dexFiles.map { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes) }
        val classes = files.flatMap { dex -> dex.classes }
        val methods = classes.flatMap { classDef -> classDef.methods }

        assertTrue(methods.any { method -> method.implementation == null })
        assertTrue(methods.any { method -> method.implementation != null })
        assertTrue(classes.any { classDef -> classDef.fields.any() && classDef.directMethods.count() > 1 && classDef.virtualMethods.any() })
        output.dexFiles.forEachIndexed { index, bytes ->

            val dex = files[index]
            val defined = dex.classes.map { classDef -> dex.typeSection.indexOf(classDef.type) }
            val compiled = dex.classes.flatMap { classDef -> classDef.methods }
                .filter { method -> method.implementation != null }
                .map { method -> method.methodIndex }

            val profile = DexFileProfiler().profile(StagedFile("classes${index + 1}.dex", bytes))

            assertEquals("classes${index + 1}.dex", profile.key)
            assertEquals(CRC32().apply { update(bytes) }.value.toInt(), profile.checksum)
            assertEquals(dex.typeSection.size, profile.typeCount)
            assertEquals(dex.methodSection.size, profile.methodCount)
            assertContentEquals(defined.sorted().toIntArray(), profile.classIndexes)
            assertContentEquals(compiled.sorted().toIntArray(), profile.methodIndexes)
        }
    }

    private fun module(name: String): ByteArray {
        return checkNotNull(DexFileProfilerTest::class.java.getResourceAsStream("/modules/$name.wasm")) { "missing module $name" }.use { stream ->
            stream.readBytes()
        }
    }

    private companion object {
        const val MIN_API = 27
    }
}
