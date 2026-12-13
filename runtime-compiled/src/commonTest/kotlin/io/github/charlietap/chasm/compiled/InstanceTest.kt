package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiled.format.UNSET_LONG
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.compiled.internal.FakeCompiledModule.Companion.EMPTY_MODULE
import io.github.charlietap.chasm.compiled.internal.MemoryResources
import io.github.charlietap.chasm.compiled.internal.compiledModuleReader
import io.github.charlietap.chasm.compiled.internal.platformTarget
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.runtime.compiled.CodeInstallation
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

class InstanceTest {

    @Test
    fun `a module is instantiated from its module table into the store`() = runBlocking<Unit> {

        val compiled = FakeCompiledModule()
        val module = loaded(compiled)

        val result = instance(store(module), module)

        assertIs<ChasmResult.Success<*>>(result)
        assertTrue(compiled.keyRead)
        assertTrue(compiled.installed)
    }

    @Test
    fun `an eager module from an input with a class missing from it fails its first instantiation`() = runBlocking<Unit> {

        val missing = "chasm.aot.FakeModule\$Code0"
        val compiled = FakeCompiledModule(classes = arrayOf(missing), initializesEagerly = true)
        val resources = MemoryResources(mapOf(moduleResource("chasm/aot/FakeModule") to EMPTY_MODULE.bytes))
        val module = compiledModuleReader().read(compiled, resources, artifact = InstanceTest::class.java.classLoader).expect("loads")

        val result = instance(store(module), module)

        val message = "class $missing of the module is missing from the input, does not link, or is defined by another class loader"
        assertEquals(ChasmResult.Error(ExecutionError.Unsupported(message)), result)
        assertFalse(compiled.installed)
    }

    @Test
    fun `a module compiled for another runtime is rejected before anything else is read from it`() {

        val compiled = FakeCompiledModule(abi = COMPILED_RUNTIME_ABI + 1, readOnlyAbi = true)

        val result = module(compiled)

        assertEquals(
            malformed("the module was compiled for runtime ABI ${COMPILED_RUNTIME_ABI + 1} but this runtime supports $COMPILED_RUNTIME_ABI"),
            result,
        )
        assertFalse(compiled.keyRead, "a rejected module opened its module table")
    }

    @Test
    fun `a module compiled before its metadata existed is rejected`() {

        val compiled = FakeCompiledModule(missingAbi = true)

        val result = module(compiled)

        assertEquals(malformed("the module was compiled for an older runtime"), result)
        assertFalse(compiled.keyRead, "a rejected module opened its module table")
    }

    @Test
    fun `a module whose settings are out of range is rejected`() {

        val modules = listOf(
            FakeCompiledModule(fuel = -2),
            FakeCompiledModule(linearMemoryBytes = -2),
            FakeCompiledModule(gcHeapBytes = -2),
            FakeCompiledModule(tableBytes = -2),
            FakeCompiledModule(stackBytes = -2),
        )

        modules.forEach { compiled ->
            assertEquals(malformed("the module's settings are invalid"), module(compiled))
            assertFalse(compiled.keyRead, "a rejected module opened its module table")
        }
    }

    @Test
    fun `an unset stack limit gives the store the platform default`() = runBlocking<Unit> {

        val defaults = generate(fixture(LIMITS)).compiledModule()
        val small = generate(fixture(LIMITS), JvmOptions(runtime = RuntimeConfig(limits = Limits(memory = MemoryLimits(stack = Bytes(SMALL_STACK_BYTES)))))).compiledModule()
        val deep = listOf(I32(DEEP_RECURSION))

        val unset = function(instance(store(defaults), defaults).expect("instantiates"), "recurse")(deep)
        val limited = function(instance(store(small), small).expect("instantiates"), "recurse")(deep)

        assertEquals(ChasmResult.Success(listOf(I32(DEEP_RECURSION))), unset)
        val trapped = assertIs<ExecutionError.Trapped>(assertIs<ChasmResult.Error<*>>(limited).error)
        assertEquals(TrapReason.CALL_STACK_EXHAUSTED, trapped.trap.reason)
    }

    private fun loaded(compiled: FakeCompiledModule): Module {

        val resources = MemoryResources(mapOf(moduleResource("chasm/aot/FakeModule") to EMPTY_MODULE.bytes))

        return compiledModuleReader().read(compiled, resources, artifact = null).expect("loads")
    }

    private fun malformed(reason: String): ChasmResult.Error<ModuleError.Malformed> {
        return ChasmResult.Error(ModuleError.Malformed("Compiled module rejected: $reason"))
    }

    private inner class FakeCompiledModule(
        private val abi: Int = COMPILED_RUNTIME_ABI,
        private val readOnlyAbi: Boolean = false,
        private val missingAbi: Boolean = false,
        private val fuel: Long = UNSET_LONG,
        private val linearMemoryBytes: Long = UNSET_LONG,
        private val gcHeapBytes: Long = UNSET_LONG,
        private val tableBytes: Long = UNSET_LONG,
        private val stackBytes: Long = UNSET_LONG,
        private val classes: Array<String> = emptyArray(),
        private val initializesEagerly: Boolean = false,
    ) : CompiledModule {

        var keyRead = false

        var installed = false

        override fun install(installation: CodeInstallation) {
            installed = true
        }

        override fun moduleKey(): Long {
            keyRead = true
            return EMPTY_MODULE.key
        }

        override fun resourceRoot(): String {
            return "chasm/aot/FakeModule"
        }

        override fun target(): Int {
            return setting { platformTarget().code }
        }

        override fun byteArrayBaseOffset(): Long {
            return setting { UNPINNED_OFFSET }
        }

        override fun classes(): Array<String> {
            return setting { classes }
        }

        override fun initializesEagerly(): Boolean {
            return setting { initializesEagerly }
        }

        override fun newStruct(
            type: Int,
            rtt: Any,
        ): Any {
            throw UnsupportedOperationException("the fake module declares no struct types")
        }

        override fun runtimeAbi(): Int {

            if (missingAbi) {
                throw AbstractMethodError("runtimeAbi")
            }

            return abi
        }

        override fun interrupts(): Boolean {
            return setting { false }
        }

        override fun stacktraces(): Boolean {
            return setting { false }
        }

        override fun trapSitesStamp(): Long {
            return setting { UNSET_LONG }
        }

        override fun fuel(): Long {
            return setting { fuel }
        }

        override fun linearMemoryBytes(): Long {
            return setting { linearMemoryBytes }
        }

        override fun gcHeapBytes(): Long {
            return setting { gcHeapBytes }
        }

        override fun tableBytes(): Long {
            return setting { tableBytes }
        }

        override fun stackBytes(): Long {
            return setting { stackBytes }
        }

        override fun trapOnGrowthFailure(): Boolean {
            return setting { false }
        }

        override fun mapsFaults(): Boolean {
            return setting { false }
        }

        private inline fun <T> setting(value: () -> T): T {

            if (readOnlyAbi) {
                fail("only the runtime ABI may be read from a module for another runtime")
            }

            return value()
        }
    }

    private companion object {
        const val LIMITS = "limits"
        const val SMALL_STACK_BYTES = 4L * 1024L
        const val DEEP_RECURSION = 1_000
    }
}
