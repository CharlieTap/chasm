package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiler.backend.abi.binaryName
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.module.ModuleDeclarationsFactory
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.dexter.DexterOptions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DexFileAssemblyTest {

    private val module = decodeModule(fixture("calls"))

    private val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }

    @Test
    fun `a full file at assembly continues in another file whose classes are the same`() {

        val ample = lower(module, code, OPTIONS)
        val tiny = lower(module, code, OPTIONS.copy(dexterLimits = TINY))

        assertEquals(1, ample.dex.size)
        assertTrue(tiny.dex.size > ample.dex.size, "${tiny.dex.size} files")
        assertEquals(classes(ample.dex).sorted(), classes(tiny.dex).sorted())
        assertEquals(ample.classes, tiny.classes)
    }

    @Test
    fun `assembly gives the same bytes on one worker and several`() {

        val options = OPTIONS.copy(dexterLimits = TINY)
        val serial = lower(module, code, options)
        val parallel = lower(module, code, options, ThreadTaskExecutor())

        assertEquals(serial.dex.size, parallel.dex.size)
        serial.dex.indices.forEach { file -> assertContentEquals(serial.dex[file], parallel.dex[file], "file $file") }
    }

    @Test
    fun `whole planned files and files cut into units give the same bytes`() {

        listOf(LARGE_FUNCTIONS, SMALL_FUNCTIONS).forEach { functions ->
            val module = decodeModule(twoShapeModule(narrow = functions, wide = functions, steps = STEPS))
            val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
            val whole = lower(module, code, OPTIONS, processors = 1)
            val cut = lower(module, code, OPTIONS, processors = PROCESSORS)
            val cutPlan = dexModuleContext(module, code, OPTIONS, ModuleDeclarationsFactory(module), PROCESSORS).plan.classes

            assertTrue(cutPlan.units.size > cutPlan.files.size, "$functions functions")

            assertEquals(whole.dex.size, cut.dex.size, "$functions functions")
            whole.dex.indices.forEach { file -> assertContentEquals(whole.dex[file], cut.dex[file], "$functions functions file $file") }
        }
    }

    private fun classes(dex: List<ByteArray>): List<String> {
        return dex.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }.map { classDef -> binaryName(classDef.type) }
    }

    private class ThreadTaskExecutor : ParallelTaskExecutor {

        override val parallelism: Int = PROCESSORS

        override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {

            val results = arrayOfNulls<Any?>(tasks.size)
            val failures = arrayOfNulls<Throwable>(tasks.size)
            val threads = tasks.mapIndexed { index, task ->
                Thread {
                    try {
                        results[index] = task(ParallelTaskScope {})
                    } catch (failure: Throwable) {
                        failures[index] = failure
                    }
                }.apply(Thread::start)
            }
            threads.forEach(Thread::join)
            failures.firstOrNull { failure -> failure != null }?.let { failure -> throw failure }

            @Suppress("UNCHECKED_CAST")
            return results.asList() as List<T>
        }
    }

    private companion object {
        const val LARGE_FUNCTIONS = 150
        const val SMALL_FUNCTIONS = 60
        const val STEPS = 120
        const val PROCESSORS = 8
        val OPTIONS = DexOptions(byteArrayBaseOffset = 16L)
        val TINY: DexterOptions.() -> Unit = {
            maxStrings = 72
            maxTypes = 32
            maxFieldReferences = 32
            maxMethodReferences = 32
        }
    }
}
