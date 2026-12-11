package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.HeapTypeDecoder
import io.github.charlietap.chasm.compiled.format.MODULE_TABLE_HEADER_BYTES
import io.github.charlietap.chasm.compiled.format.ModuleTableReader
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiled.format.UNSET_LONG
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_MODULE
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSetting
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSettings
import io.github.charlietap.chasm.compiler.backend.abi.binaryName
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttKeys
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.driver.CompileFailure
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.Fuel
import io.github.charlietap.chasm.config.GrowthFailureStrategy
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.dexter.DexterOptions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ModuleClassTest {

    @Test
    fun `the entry class implements CompiledModule`() {

        val entry = classes(generate(decodeModule(fixture("gc")), OPTIONS).dex).getValue(ENTRY)

        assertEquals(listOf(COMPILED_MODULE), entry.interfaces)
        assertEquals(listOf("COMPILED"), entry.staticFields.map { field -> field.name })
        assertEquals(ENTRY, entry.staticFields.single().type)
    }

    @Test
    fun `a module with more resources than one binding class holds splits its binding`() {

        val classes = classes(generate(decodeModule(fixture("calls")), SPLIT_BINDING).dex)
        val parts = classes.keys.filter { name -> name.startsWith(BINDING_PART) }

        assertTrue(parts.isNotEmpty())
        assertTrue(parts.all { part -> classes.getValue(part).instanceFields.count() <= 4 })
        assertEquals(parts.sorted(), classes.getValue(BINDING).instanceFields.map { field -> field.type }.filter { type -> type.startsWith(BINDING_PART) }.sorted())
    }

    @Test
    fun `a module that uses no resource still has its root binding`() {

        val classes = classes(generate(decodeModule(fixture("scalar")), SPLIT_BINDING).dex)

        assertTrue(BINDING in classes)
        assertTrue(classes.keys.none { name -> name.startsWith(BINDING_PART) })
    }

    @Test
    fun `a field several parts beyond the root is read through the root's part field`() {

        val generated = generate(decodeModule(fixture("calls")), SPLIT_BINDING)
        val smali = renderSmali(generated.dex)
        val partRead = Regex("""iget-object (v\d+), \1, ${Regex.escape(BINDING)}->part(\d+):""")

        assertTrue(partRead.findAll(smali).any { read -> read.groupValues[2].toInt() > 1 })
    }

    @Test
    fun `a module whose only bound fields sit in later parts binds a primitive and a reference there`() {

        val classes = classes(generate(decodeModule(fixture("sparse_binding")), SPLIT_BINDING).dex)
        val laterFields = classes.filterKeys { name -> name.startsWith(BINDING_PART) && name.removePrefix(BINDING_PART).removeSuffix(";").toInt() > 1 }
            .values.flatMap { part -> part.instanceFields.map { field -> field.type } }

        assertTrue("I" in laterFields, laterFields.toString())
        assertTrue(laterFields.any { type -> type.startsWith("L") }, laterFields.toString())
    }

    @Test
    fun `settings read back`() {

        val generated = generate(decodeModule(fixture("memory")), OPTIONS)
        val entry = classes(generated.dex).getValue(ENTRY)
        val resource = checkNotNull(generated.resource(moduleResource("chasm/dex/WasmModule")))
        val moduleKey = ModuleTableReader(HeapTypeDecoder()).header(resource.copyOf(MODULE_TABLE_HEADER_BYTES)).key
        val sites = checkNotNull(generated.resource(trapSitesResource("chasm/dex/WasmModule")))
        val expected = ModuleSettings(OPTIONS.runtime, ArtifactTarget.ART, BYTE_ARRAY_BASE, mapsFaults = true, TrapSitesStamper().stamp(sites))
            .constants(moduleKey)

        expected.forEach { setting ->
            val literal = literal(entry.method(setting.name))
            val value = when (setting) {
                is ModuleSetting.IntSetting -> setting.value.toLong()
                is ModuleSetting.LongSetting -> setting.value
                is ModuleSetting.BooleanSetting -> if (setting.value) 1L else 0L
            }
            assertEquals(value, literal, setting.name)
        }
        assertEquals(1L, literal(entry.method("initializesEagerly")))
        assertEquals(listOf("chasm/dex/WasmModule"), strings(entry.method("resourceRoot")))
    }

    @Test
    fun `a module compiled without stack traces leaves the trap sites stamp unset`() {

        val entry = classes(generate(decodeModule(fixture("memory")), DexOptions()).dex).getValue(ENTRY)

        assertEquals(UNSET_LONG, literal(entry.method("trapSitesStamp")))
    }

    @Test
    fun `a module that never reads memory through the byte array base leaves it unpinned`() {

        val entry = classes(generate(decodeModule(UNREAD_MEMORY), OPTIONS).dex).getValue(ENTRY)

        assertEquals(UNPINNED_OFFSET, literal(entry.method("byteArrayBaseOffset")))
    }

    @Test
    fun `the class inventory lists every generated class but the entry, signature interfaces included`() {

        val generated = generate(decodeModule(fixture("calls")), OPTIONS)
        val classes = classes(generated.dex)
        val entry = classes.getValue(ENTRY)
        val inventory = entry.methods.filter { method -> method.name.startsWith("classes") && method.name != "classes" }
            .sortedBy { method -> method.name.removePrefix("classes").toInt() }
            .flatMap(::strings)

        assertEquals(classes.keys.filter { type -> type != ENTRY }.map(::binaryName).sorted(), inventory.sorted())
        assertTrue(inventory.any { name -> name.contains("\$Sig") })
    }

    @Test
    fun `struct lanes match the storage plans`() {

        val module = decodeModule(fixture("gc"))
        val resource = checkNotNull(generate(module, OPTIONS).resource(moduleResource("chasm/dex/WasmModule")))
        val reader = ModuleTableReader(HeapTypeDecoder())
        val header = reader.header(resource.copyOf(MODULE_TABLE_HEADER_BYTES))
        val lanes = reader.table(resource.copyOf(header.tableLength)).structLanes()
        val expected = StructLanes(StoragePlans(module.definedTypes, RttKeys(module.definedTypes), STORAGE_FAMILY), module.definedTypes, StructSizes(ArtifactTarget.ART)).encode()

        assertTrue(expected.isNotEmpty())
        assertContentEquals(expected, lanes)
    }

    @Test
    fun `metadata spans several files under tiny id limits and names the same classes`() {

        val module = decodeModule(fixture("gc"))
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }
        val generated = lower(module, code, OPTIONS.copy(dexterLimits = TINY))
        val metadata = generated.dex.filter { bytes ->
            classes(listOf(bytes)).keys.none { type -> type.contains("\$Code") || type.contains("\$Entry") }
        }

        assertTrue(metadata.size > 1, "metadata files: ${metadata.size}")
        assertEquals(generate(module, OPTIONS).classes.sorted(), generated.classes.sorted())
    }

    @Test
    fun `a class too large for an empty file fails the compile as too large`() {

        val module = decodeModule(fixture("gc"))
        val code = ModuleCompiler(module).getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val failure = assertIs<CompileFailure.OutputTooLarge>(lowerResult(module, code, OPTIONS.copy(dexterLimits = IMPOSSIBLE)).getError())

        assertTrue(failure.message.isNotEmpty())
    }

    private fun classes(dex: List<ByteArray>): Map<String, DexBackedClassDef> {
        return dex.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }.associateBy { classDef -> classDef.type }
    }

    private fun DexBackedClassDef.method(name: String): Method {
        return methods.single { method -> method.name == name }
    }

    private fun literal(method: Method): Long {
        return method.implementation!!.instructions.filterIsInstance<WideLiteralInstruction>().single().wideLiteral
    }

    private fun strings(method: Method): List<String> {
        return method.implementation!!.instructions
            .mapNotNull { instruction -> ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string }
    }

    private companion object {
        const val ENTRY = "Lchasm/dex/WasmModule;"
        const val BYTE_ARRAY_BASE = 16L

        val OPTIONS = DexOptions(
            runtime = RuntimeConfig(
                interrupts = true,
                stacktraces = true,
                limits = Limits(
                    cpu = CpuLimits.Metered(Fuel(1_000)),
                    memory = MemoryLimits(
                        linearMemory = Bytes(1_048_576),
                        gcHeap = Bytes(2_097_152),
                        tables = Bytes(4_096),
                        stack = Bytes(8_192),
                        onGrowthFailure = GrowthFailureStrategy.Trap,
                    ),
                ),
            ),
            byteArrayBaseOffset = BYTE_ARRAY_BASE,
        )

        val TINY: DexterOptions.() -> Unit = {
            maxStrings = 72
            maxTypes = 32
            maxFieldReferences = 32
            maxMethodReferences = 32
        }
        val IMPOSSIBLE: DexterOptions.() -> Unit = {
            maxTypes = 2
        }

        val UNREAD_MEMORY = byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00, 0x05, 0x03, 0x01, 0x00, 0x01)

        const val BINDING = "Lchasm/dex/WasmModule\$Binding;"

        const val BINDING_PART = "Lchasm/dex/WasmModule\$BindingPart"

        val SPLIT_BINDING = DexOptions(byteArrayBaseOffset = 16L, bindingLimits = BindingLimits(fieldsPerClass = 4, fieldsPerMethod = 2))
    }
}
