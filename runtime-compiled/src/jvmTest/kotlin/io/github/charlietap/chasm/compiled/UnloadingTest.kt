package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.compiled.internal.ManagedMemory
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.CompileTarget
import io.github.charlietap.chasm.jvm.compile
import io.github.charlietap.chasm.runtime.instance.MemoryInstance
import kotlinx.coroutines.runBlocking
import java.lang.ref.WeakReference
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class UnloadingTest {

    @Test
    fun `a compiled module's classes are collected once its loader is dropped`() {

        val directory = Files.createTempDirectory("unloading")
        val jar = directory.resolve("declarations.jar")

        try {

            val config = CompileConfig(ENTRY_CLASS, CompileTarget.HOTSPOT, RuntimeConfig(stacktraces = true))
            runBlocking { compile(fixture("declarations"), ClassOutput.jar(jar), config) }.expect("compiles")

            assertCollected(loadInvokeAndForget(jar))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a compiled module with GC types is collected once its store and loader are unreachable`() {

        val directory = Files.createTempDirectory("unloading")
        val jar = directory.resolve("managed_objects.jar")

        try {

            val config = CompileConfig(GC_ENTRY_CLASS, CompileTarget.HOTSPOT, RuntimeConfig())
            runBlocking { compile(fixture("managed_objects"), ClassOutput.jar(jar), config) }.expect("compiles")

            assertCollected(loadAllocateAndForget(jar))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a module loaded from a jar is collected with its loader`() {

        val directory = Files.createTempDirectory("unloading")
        val jar = directory.resolve("declarations.jar")

        try {

            val config = CompileConfig(ENTRY_CLASS, CompileTarget.HOTSPOT, RuntimeConfig(stacktraces = true))
            runBlocking { compile(fixture("declarations"), ClassOutput.jar(jar), config) }.expect("compiles")

            assertCollected(loadJarInvokeAndForget(jar))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a compiled store is collected while its module stays loaded`() {

        val directory = Files.createTempDirectory("unloading")
        val jar = directory.resolve("declarations.jar")

        try {

            val config = CompileConfig(ENTRY_CLASS, CompileTarget.HOTSPOT, RuntimeConfig(stacktraces = true))
            runBlocking { compile(fixture("declarations"), ClassOutput.jar(jar), config) }.expect("compiles")
            val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")

            val memory = memoryOfForgottenStore(module)
            awaitCollected(memory)

            assertNull(memory.get(), "the store's memory is still reachable")
            assertNotNull((module._payload() as CompiledModulePayload).compiled.javaClass.classLoader)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun assertCollected(loaderReference: WeakReference<ClassLoader>) {

        val attempts = awaitCollected(loaderReference)

        assertNull(loaderReference.get(), "the module's class loader is still reachable after $attempts collections")
    }

    private fun awaitCollected(reference: WeakReference<*>): Int {

        var attempts = 0
        while (reference.get() != null && attempts < GC_ATTEMPTS) {
            System.gc()
            Thread.sleep(GC_PAUSE_MILLIS)
            attempts++
        }

        return attempts
    }

    private fun memoryOfForgottenStore(module: Module): WeakReference<MemoryInstance> {

        val store = store(module)
        val instance = runBlocking { instance(store, module) }.expect("instantiates")
        val memory = memory(store, memoryType(limits = limits(min = 1u, max = 1u)))

        assertEquals(listOf(I32(42)), function(instance, "active_data")().expect("active_data"))

        return WeakReference((memory._payload() as ManagedMemory).instance)
    }

    private fun loadAllocateAndForget(jar: Path): WeakReference<ClassLoader> {

        val loader = URLClassLoader(arrayOf(jar.toUri().toURL()), CompiledModule::class.java.classLoader)
        val compiled = loader.loadClass(GC_ENTRY_CLASS).getField("COMPILED").get(null) as CompiledModule
        val module = module(compiled).expect("loads")
        val store = store(module)
        val instance = runBlocking { instance(store, module) }.expect("instantiates")

        val point = function(instance, "make_point")(listOf(I32(4), I32(5))).expect("make_point").single()
        function(instance, "keep")(listOf(point)).expect("keep")
        val kept = function(instance, "kept")().expect("kept").single()

        assertEquals(listOf(I32(4)), function(instance, "x")(listOf(kept)).expect("x"))

        loader.close()

        return WeakReference(loader)
    }

    private fun loadInvokeAndForget(jar: Path): WeakReference<ClassLoader> {

        val loader = URLClassLoader(arrayOf(jar.toUri().toURL()), CompiledModule::class.java.classLoader)
        val compiled = loader.loadClass(ENTRY_CLASS).getField("COMPILED").get(null) as CompiledModule
        val module = module(compiled).expect("loads")

        assertSame(loader, compiled.javaClass.classLoader)
        invokeAndForget(module)
        loader.close()

        return WeakReference(loader)
    }

    private fun loadJarInvokeAndForget(jar: Path): WeakReference<ClassLoader> {

        val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")
        val loader = checkNotNull((module._payload() as CompiledModulePayload).compiled.javaClass.classLoader)

        invokeAndForget(module)

        return WeakReference(loader)
    }

    private fun invokeAndForget(module: Module) {

        val store = store(module)
        val instance = runBlocking { instance(store, module) }.expect("instantiates")

        assertEquals(listOf(I32(42)), function(instance, "active_data")().expect("active_data"))

        val result = function(instance, "call_direct")(listOf(I32(5), I32(1)))
        val trapped = assertIs<ExecutionError.Trapped>(assertIs<ChasmResult.Error<*>>(result).error)
        val frame = checkNotNull(trapped.trap.stackTrace).frames.first()

        assertEquals(TrapReason.OTHER, trapped.trap.reason)
        assertEquals("declarations", frame.moduleName)
        assertEquals("call_direct", frame.functionName)
        assertEquals(0x123, frame.wasmOffset)
    }

    private companion object {
        const val ENTRY_CLASS = "chasm.aot.unloading.WasmModule"
        const val GC_ENTRY_CLASS = "chasm.aot.unloading.gc.WasmModule"
        const val GC_ATTEMPTS = 20
        const val GC_PAUSE_MILLIS = 50L
    }
}
