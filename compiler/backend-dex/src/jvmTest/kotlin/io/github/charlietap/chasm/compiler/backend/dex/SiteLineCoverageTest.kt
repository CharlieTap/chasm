package io.github.charlietap.chasm.compiler.backend.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.debug.LineNumber
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiled.format.TRAP_SITES_EXTENSION
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiler.backend.abi.DIVIDE_BY_ZERO
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.SilentShapeLedger
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SiteLineCoverageTest {

    @Test
    fun `every throwing instruction of a traced function method is covered by a site line`() {

        val root = System.getProperty("codegen.shapes")?.let(::File) ?: return

        listOf("2.0/sqlite3.wasm", "3.0/kotlinx_serialization_json.wasm").forEach { path ->
            val module = decodeModule(File(root, path).readBytes())
            val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = true, devirtualiseIndirectCalls = false)
                .getOrThrow { error -> IllegalStateException(error.toString()) }
            val options = DexOptions(entryClass = "chasm.sites.WasmModule", runtime = RuntimeConfig(stacktraces = true), byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET)
            val methodSites = ConcurrentHashMap<String, MethodSites>()
            val lowerer = FunctionLowerer { worker, function, file, builder ->
                ShapingFunctionLowerer(NoChunkHelpers(), SilentShapeLedger()).lower(worker, function, file, builder).also { outcome ->
                    if (outcome is FunctionOutcome.Emitted) {
                        val methods = if (outcome.methods.size == 1) outcome.methods else outcome.methods.drop(1)
                        methods.zip(outcome.sites).forEach { (methodRef, sites) -> methodSites["${methodRef.owner}.${methodRef.name}"] = sites }
                    }
                }
            }

            val sealed = lower(module, code, options, backend = LoweringBackend(DexBackend(options), lowerer))

            var checked = 0
            sealed.dexFiles.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(26), bytes).classes }.forEach { classDef ->
                classDef.methods.forEach { method ->
                    val sites = methodSites["${classDef.type}.${method.name}"]
                    val implementation = method.implementation
                    if (sites != null && implementation != null) {
                        val name = "$path ${classDef.type}.${method.name}"
                        val lines = implementation.debugItems.filterIsInstance<LineNumber>()
                        var address = 0
                        implementation.instructions.forEach { instruction ->
                            if (instruction.opcode.canThrow()) {
                                val covered = lines.any { line -> line.codeAddress <= address }
                                assertTrue(covered, "$name has a throwing ${instruction.opcode.name} at $address before any line")
                            }
                            address += instruction.codeUnits
                        }
                        val numbers = lines.map { line -> line.lineNumber }
                        assertTrue(numbers.all { line -> line in 1..sites.size }, "$name lines $numbers outside 1..${sites.size}")
                        assertEquals(sites.size, numbers.maxOrNull() ?: 0, name)
                        checked++
                    }
                }
            }
            assertTrue(checked > 0, path)
            assertEquals(methodSites.size, checked, path)
        }
    }

    @Test
    fun `two consecutive trapping instructions each resolve to their own offset`() {

        val bytes = fixture("two_sites")
        val module = decodeModule(bytes)
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = true, devirtualiseIndirectCalls = false)
            .getOrThrow { error -> IllegalStateException(error.toString()) }
        val offsets = WasmFunctionBodyOffsets(ModuleConfig(), bytes).map { functionOffsets -> checkNotNull(functionOffsets) }
        val options = DexOptions(entryClass = "chasm.sites.WasmModule", runtime = RuntimeConfig(stacktraces = true), byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET)

        val sealed = lowerResult(module, code, options, locations = SourceLocations.Recorded(offsets.toTypedArray()))
            .getOrThrow { failure -> IllegalStateException(failure.toString()) }

        val resource = sealed.resources.single { resource -> resource.path.endsWith(".$TRAP_SITES_EXTENSION") }
        val sites = checkNotNull(checkNotNull(TrapSitesOpener().open(resource.bytes)).function(0))
        val trapOffsets = ArrayList<Int>()
        sealed.dexFiles.flatMap { dex -> DexBackedDexFile(Opcodes.forApi(26), dex).classes }.forEach { classDef ->
            classDef.methods.mapNotNull { method -> method.implementation }.forEach { implementation ->
                val lines = implementation.debugItems.filterIsInstance<LineNumber>()
                var address = 0
                implementation.instructions.forEach { instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference
                    if (reference is MethodReference && reference.name == DIVIDE_BY_ZERO.name) {
                        val line = lines.last { line -> line.codeAddress <= address }
                        trapOffsets += sites.offset(line.lineNumber - 1)
                    }
                    address += instruction.codeUnits
                }
            }
        }
        assertEquals(listOf(0x33, 0x34), trapOffsets)
    }
}
