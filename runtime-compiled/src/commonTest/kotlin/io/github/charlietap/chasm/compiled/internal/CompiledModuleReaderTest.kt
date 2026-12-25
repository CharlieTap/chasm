package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.assertRejected
import io.github.charlietap.chasm.compiled.code.GeneratedClassLoader
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.code.generateWithTrapSites
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.HeapTypeDecoder
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.TARGET_ART
import io.github.charlietap.chasm.compiled.format.TARGET_HOTSPOT
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.Klaas
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.fail

class CompiledModuleReaderTest {

    private val reader = CompiledModuleReader(
        abi = COMPILED_RUNTIME_ABI,
        target = ArtifactTarget.HOTSPOT,
        byteArrayLayout = FixedByteArrayLayout(BYTE_ARRAY_BASE),
        ownership = ClassOwnership(),
        settings = RuntimeSettings(),
        trapSites = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener()),
        initializer = RefusingInitializer(),
        ownedClasses = OwnedClassResolver(),
        loaderClasses = LoaderClassResolver(),
        tables = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())),
        definitions = ModuleDefinitions(),
        plans = InstantiationPlanReader(ProgramDecoder(HeapTypeDecoder())),
    )

    private val resources = FakeCompiledModule.emptyResources()

    private val otherAbi = "the module was compiled for runtime ABI ${COMPILED_RUNTIME_ABI + 1} " +
        "but this runtime supports $COMPILED_RUNTIME_ABI"

    @Test
    fun `a module compiled for another ABI is incompatible`() {

        val result = reader.read(FakeCompiledModule(abi = COMPILED_RUNTIME_ABI + 1, target = TARGET_HOTSPOT), resources, artifact = null)

        assertRejected<CompiledModuleError.Incompatible>(otherAbi, result)
    }

    @Test
    fun `the class inventory of a module compiled for another ABI is never read`() {

        val compiled = FakeCompiledModule(
            abi = COMPILED_RUNTIME_ABI + 1,
            target = TARGET_HOTSPOT,
            classes = { fail("the inventory of a module for another runtime was read") },
        )

        val result = reader.read(compiled, resources, artifact = BrokenClasses())

        assertRejected<CompiledModuleError.Incompatible>(otherAbi, result)
    }

    @Test
    fun `a module compiled for an older runtime ABI is refused before its classes are read`() {

        val compiled = FakeCompiledModule(
            abi = PREVIOUS_RUNTIME_ABI,
            target = TARGET_HOTSPOT,
            classes = { fail("the inventory of a module for an older runtime was read") },
        )

        val result = reader.read(compiled, resources, artifact = BrokenClasses())

        assertRejected<CompiledModuleError.Incompatible>("the module was compiled for runtime ABI $PREVIOUS_RUNTIME_ABI but this runtime supports $COMPILED_RUNTIME_ABI", result)
    }

    @Test
    fun `a module compiled for this runtime ABI is refused by a runtime of the previous ABI`() {

        val previous = CompiledModuleReader(
            abi = PREVIOUS_RUNTIME_ABI,
            target = ArtifactTarget.HOTSPOT,
            byteArrayLayout = FixedByteArrayLayout(BYTE_ARRAY_BASE),
            ownership = ClassOwnership(),
            settings = RuntimeSettings(),
            trapSites = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener()),
            initializer = RefusingInitializer(),
            ownedClasses = OwnedClassResolver(),
            loaderClasses = LoaderClassResolver(),
            tables = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())),
            definitions = ModuleDefinitions(),
            plans = InstantiationPlanReader(ProgramDecoder(HeapTypeDecoder())),
        )

        val result = previous.read(FakeCompiledModule(target = TARGET_HOTSPOT), resources, artifact = null)

        assertRejected<CompiledModuleError.Incompatible>("the module was compiled for runtime ABI $COMPILED_RUNTIME_ABI but this runtime supports $PREVIOUS_RUNTIME_ABI", result)
    }

    @Test
    fun `a module compiled by this compiler is refused by a runtime of the previous ABI`() {

        val generated = generate(fixture(ADD))
        val compiled = GeneratedClassLoader(generated).loadClass(generated.moduleClass).getField(COMPILED_FIELD).get(null) as CompiledModule
        val previous = CompiledModuleReader(
            abi = PREVIOUS_RUNTIME_ABI,
            target = platformTarget(),
            byteArrayLayout = FixedByteArrayLayout(BYTE_ARRAY_BASE),
            ownership = ClassOwnership(),
            settings = RuntimeSettings(),
            trapSites = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener()),
            initializer = RefusingInitializer(),
            ownedClasses = OwnedClassResolver(),
            loaderClasses = LoaderClassResolver(),
            tables = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())),
            definitions = ModuleDefinitions(),
            plans = InstantiationPlanReader(ProgramDecoder(HeapTypeDecoder())),
        )

        val result = previous.read(compiled, resources, artifact = null)

        assertRejected<CompiledModuleError.Incompatible>("the module was compiled for runtime ABI $COMPILED_RUNTIME_ABI but this runtime supports $PREVIOUS_RUNTIME_ABI", result)
    }

    @Test
    fun `the class inventory of a module loaded without an artifact is read only when it initialises eagerly`() {

        val compiled = FakeCompiledModule(
            target = TARGET_HOTSPOT,
            classes = { fail("the inventory of a module from the class path was read") },
        )

        val result = reader.read(compiled, resources, artifact = null)

        assertIs<ChasmResult.Success<*>>(result)
    }

    @Test
    fun `an inventory class that fails to link is malformed`() {

        val compiled = FakeCompiledModule(target = TARGET_HOTSPOT, classes = { arrayOf(BROKEN_CLASS) })

        val result = reader.read(compiled, resources, artifact = BrokenClasses())

        assertRejected<CompiledModuleError.Malformed>("class $BROKEN_CLASS of the module is missing from the input, does not link, or is defined by another class loader", result)
    }

    @Test
    fun `an eager module with a class that fails to link loads and leaves the check to its first instantiation`() {

        val compiled = FakeCompiledModule(target = TARGET_HOTSPOT, initializesEagerly = true, classes = { arrayOf(BROKEN_CLASS) })

        val result = reader.read(compiled, resources, artifact = BrokenClasses())

        assertIs<ChasmResult.Success<*>>(result)
    }

    @Test
    fun `a module compiled for another target is incompatible`() {

        val result = reader.read(FakeCompiledModule(target = TARGET_ART), resources, artifact = null)

        assertRejected<CompiledModuleError.Incompatible>("the module was compiled for ART but this runtime runs on HotSpot", result)
    }

    @Test
    fun `a pinned byte array offset that differs from the VM's is incompatible`() {

        val compiled = FakeCompiledModule(target = TARGET_HOTSPOT, byteArrayBaseOffset = BYTE_ARRAY_BASE - 4)

        val result = reader.read(compiled, resources, artifact = null)

        val reason = "the module reads byte arrays at offset ${BYTE_ARRAY_BASE - 4} but this VM keeps them at $BYTE_ARRAY_BASE"
        assertRejected<CompiledModuleError.Incompatible>(reason, result)
    }

    @Test
    fun `an unpinned offset loads`() {

        val unpinned = FakeCompiledModule(target = TARGET_HOTSPOT, byteArrayBaseOffset = UNPINNED_OFFSET)
        val pinned = FakeCompiledModule(target = TARGET_HOTSPOT, byteArrayBaseOffset = BYTE_ARRAY_BASE)

        assertIs<ChasmResult.Success<*>>(reader.read(unpinned, resources, artifact = null))
        assertIs<ChasmResult.Success<*>>(reader.read(pinned, resources, artifact = null))
    }

    @Test
    fun `an unpinned module never asks the VM for its byte array offset`() {

        val unpinnedReader = CompiledModuleReader(
            abi = COMPILED_RUNTIME_ABI,
            target = ArtifactTarget.HOTSPOT,
            byteArrayLayout = RefusingByteArrayLayout(),
            ownership = ClassOwnership(),
            settings = RuntimeSettings(),
            trapSites = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener()),
            initializer = RefusingInitializer(),
            ownedClasses = OwnedClassResolver(),
            loaderClasses = LoaderClassResolver(),
            tables = ModuleTableOpener(ModuleTableReader(HeapTypeDecoder())),
            definitions = ModuleDefinitions(),
            plans = InstantiationPlanReader(ProgramDecoder(HeapTypeDecoder())),
        )
        val unpinned = FakeCompiledModule(target = TARGET_HOTSPOT, byteArrayBaseOffset = UNPINNED_OFFSET)

        assertIs<ChasmResult.Success<*>>(unpinnedReader.read(unpinned, resources, artifact = null))
    }

    @Test
    fun `invalid settings are malformed`() {

        val result = reader.read(FakeCompiledModule(target = TARGET_HOTSPOT, fuel = -2), resources, artifact = null)

        assertRejected<CompiledModuleError.Malformed>("the module's settings are invalid", result)
    }

    @Test
    fun `a module without its module resource is malformed`() {

        val result = reader.read(FakeCompiledModule(target = TARGET_HOTSPOT), MemoryResources(emptyMap()), artifact = null)

        assertRejected<CompiledModuleError.Malformed>("resource chasm/compiled/FakeModule.chasmmodule is missing", result)
    }

    @Test
    fun `a module resource written for another build is malformed`() {

        val compiled = FakeCompiledModule(target = TARGET_HOTSPOT, moduleKey = FakeCompiledModule.EMPTY_MODULE.key + 1)

        val result = reader.read(compiled, resources, artifact = null)

        assertRejected<CompiledModuleError.Malformed>("resource chasm/compiled/FakeModule.chasmmodule belongs to another build of the module", result)
    }

    @Test
    fun `a module compiled with stack traces loads with its sites resource`() {

        val generated = generateWithTrapSites(fixture("boom"), JvmOptions(runtime = RuntimeConfig(stacktraces = true)))
        val compiled = GeneratedClassLoader(generated).loadClass(generated.moduleClass).getField(COMPILED_FIELD).get(null) as CompiledModule

        val result = compiledModuleReader().read(compiled, MemoryResources(generated.resources), artifact = null)

        assertIs<ChasmResult.Success<*>>(result)
    }

    @Test
    fun `a sites resource with one byte flipped is malformed`() {

        val generated = generateWithTrapSites(fixture("boom"), JvmOptions(runtime = RuntimeConfig(stacktraces = true)))
        val compiled = GeneratedClassLoader(generated).loadClass(generated.moduleClass).getField(COMPILED_FIELD).get(null) as CompiledModule
        val path = trapSitesResource(compiled.resourceRoot())
        val flipped = checkNotNull(generated.resources[path]).copyOf().also { bytes -> bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 1).toByte() }

        val result = compiledModuleReader().read(compiled, MemoryResources(generated.resources + (path to flipped)), artifact = null)

        assertRejected<CompiledModuleError.Malformed>("resource $path is not this module's trap site table", result)
    }

    @Test
    fun `a truncated sites resource is malformed`() {

        val generated = generateWithTrapSites(fixture("boom"), JvmOptions(runtime = RuntimeConfig(stacktraces = true)))
        val compiled = GeneratedClassLoader(generated).loadClass(generated.moduleClass).getField(COMPILED_FIELD).get(null) as CompiledModule
        val path = trapSitesResource(compiled.resourceRoot())
        val sites = checkNotNull(generated.resources[path])

        val result = compiledModuleReader().read(compiled, MemoryResources(generated.resources + (path to sites.copyOf(sites.size - 1))), artifact = null)

        assertRejected<CompiledModuleError.Malformed>("resource $path is not this module's trap site table", result)
    }

    @Test
    fun `the sites resource of another module is malformed`() {

        val generated = generateWithTrapSites(fixture("boom"), JvmOptions(runtime = RuntimeConfig(stacktraces = true)))
        val other = generateWithTrapSites(fixture(ADD), JvmOptions(runtime = RuntimeConfig(stacktraces = true)))
        val compiled = GeneratedClassLoader(generated).loadClass(generated.moduleClass).getField(COMPILED_FIELD).get(null) as CompiledModule
        val path = trapSitesResource(compiled.resourceRoot())

        val result = compiledModuleReader().read(compiled, MemoryResources(generated.resources + (path to checkNotNull(other.resources[path]))), artifact = null)

        assertRejected<CompiledModuleError.Malformed>("resource $path is not this module's trap site table", result)
    }

    private class FixedByteArrayLayout(
        private val offset: Long,
    ) : ByteArrayLayout {

        override fun baseOffset(): Long {
            return offset
        }
    }

    private class RefusingByteArrayLayout : ByteArrayLayout {

        override fun baseOffset(): Long {
            fail("a module that pins no byte array offset never reads the VM's")
        }
    }

    private class RefusingInitializer : CodeClassInitializer {

        override suspend fun initialize(
            loader: ClassLoader,
            classes: List<String>,
            resolver: ClassResolver,
        ) {
            fail("reading a module initialises no classes")
        }
    }

    private class BrokenClasses : ClassLoader(BrokenClasses::class.java.classLoader) {

        override fun findClass(name: String): Class<*> {

            if (name != BROKEN_CLASS) {
                throw ClassNotFoundException(name)
            }

            val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
            val bytes = klaas.beginClass(ClassType("L${BROKEN_CLASS.replace('.', '/')};"), ClassType("L$MISSING_SUPERCLASS;"), access = ClassAccess.Public).finish()

            return defineClass(name, bytes, 0, bytes.size)
        }
    }

    private companion object {
        const val BYTE_ARRAY_BASE = 16L
        const val CLASS_FILE_VERSION = 55
        const val BROKEN_CLASS = "chasm.compiled.reader.Broken"
        const val MISSING_SUPERCLASS = "chasm/compiled/reader/Missing"
        const val PREVIOUS_RUNTIME_ABI = COMPILED_RUNTIME_ABI - 1
        const val ADD = "add"
        const val COMPILED_FIELD = "COMPILED"
    }
}
