package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiled.format.TRAP_SITES_EXTENSION
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiler.backend.abi.DIVIDE_BY_ZERO
import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SiteLineCoverageTest {

    @Test
    fun `every throwing instruction of a traced function method is covered by a site line`() {

        val root = System.getProperty("codegen.shapes")?.let(::File) ?: return
        val throwing = setOf(
            Opcodes.IALOAD,
            Opcodes.LALOAD,
            Opcodes.FALOAD,
            Opcodes.DALOAD,
            Opcodes.AALOAD,
            Opcodes.BALOAD,
            Opcodes.CALOAD,
            Opcodes.SALOAD,
            Opcodes.IASTORE,
            Opcodes.LASTORE,
            Opcodes.FASTORE,
            Opcodes.DASTORE,
            Opcodes.AASTORE,
            Opcodes.BASTORE,
            Opcodes.CASTORE,
            Opcodes.SASTORE,
            Opcodes.IDIV,
            Opcodes.LDIV,
            Opcodes.IREM,
            Opcodes.LREM,
            Opcodes.ARRAYLENGTH,
            Opcodes.ATHROW,
            Opcodes.GETSTATIC,
            Opcodes.PUTSTATIC,
            Opcodes.GETFIELD,
            Opcodes.PUTFIELD,
            Opcodes.INVOKEVIRTUAL,
            Opcodes.INVOKESPECIAL,
            Opcodes.INVOKESTATIC,
            Opcodes.INVOKEINTERFACE,
            Opcodes.INVOKEDYNAMIC,
            Opcodes.NEW,
            Opcodes.NEWARRAY,
            Opcodes.ANEWARRAY,
            Opcodes.MULTIANEWARRAY,
            Opcodes.CHECKCAST,
            Opcodes.INSTANCEOF,
            Opcodes.MONITORENTER,
            Opcodes.MONITOREXIT,
        )
        val bitCasts = listOf(INT_BITS_TO_FLOAT, FLOAT_TO_RAW_INT_BITS, LONG_BITS_TO_DOUBLE, DOUBLE_TO_RAW_LONG_BITS)
            .map { method -> "${method.owner.removePrefix("L").removeSuffix(";")}.${method.name}" }
            .toSet()

        listOf("2.0/sqlite3.wasm", "3.0/kotlinx_serialization_json.wasm").forEach { path ->
            val module = decodeModule(File(root, path).readBytes())
            val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = true, devirtualiseIndirectCalls = false)
                .getOrThrow { error -> IllegalStateException(error.toString()) }
            val options = JvmOptions(entryClass = "chasm.sites.WasmModule", runtime = RuntimeConfig(stacktraces = true))
            val methodSites = ConcurrentHashMap<String, MethodSites>()
            val lowerer = FunctionLowerer { lowering, worker, klass, planner, function, method ->
                ShapingFunctionLowerer().lower(lowering, worker, klass, planner, function, method).also { result ->
                    if (result is FunctionResult.Lowered) {
                        val outcome = result.outcome
                        val methods = if (outcome.methods.size == 1) outcome.methods else outcome.methods.drop(1)
                        methods.zip(outcome.sites).forEach { (methodRef, sites) -> methodSites["${methodRef.owner}.${methodRef.name}"] = sites }
                    }
                }
            }

            val sealed = lowerModule(module, code, options, backend = LoweringBackend(ClassBackend(options), lowerer))

            var checked = 0
            sealed.classFiles.forEach { file ->
                val node = ClassNode()
                ClassReader(file.bytes).accept(node, 0)
                node.methods.forEach { method ->
                    val sites = methodSites["L${node.name};.${method.name}"]
                    if (sites != null) {
                        val name = "$path ${node.name}.${method.name}"
                        val lines = ArrayList<Int>()
                        method.instructions.forEach { instruction ->
                            if (instruction is LineNumberNode) {
                                lines += instruction.line
                            } else if (instruction.opcode in throwing) {
                                val bitCast = instruction is MethodInsnNode && "${instruction.owner}.${instruction.name}" in bitCasts
                                assertTrue(bitCast || lines.isNotEmpty(), "$name has a throwing instruction before any line")
                            }
                        }
                        assertTrue(lines.all { line -> line in 1..sites.size }, "$name lines $lines outside 1..${sites.size}")
                        assertEquals(sites.size, lines.maxOrNull() ?: 0, name)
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
        val options = JvmOptions(entryClass = "chasm.sites.WasmModule", runtime = RuntimeConfig(stacktraces = true))

        val sealed = lowerModule(module, code, options, locations = SourceLocations.Recorded(offsets.toTypedArray()))

        val resource = sealed.resources.single { resource -> resource.path.endsWith(".$TRAP_SITES_EXTENSION") }
        val sites = checkNotNull(checkNotNull(TrapSitesOpener().open(resource.bytes)).function(0))
        val trapOffsets = ArrayList<Int>()
        sealed.classFiles.forEach { file ->
            val node = ClassNode()
            ClassReader(file.bytes).accept(node, 0)
            node.methods.forEach { method ->
                var line = 0
                method.instructions.forEach { instruction ->
                    if (instruction is LineNumberNode) {
                        line = instruction.line
                    } else if (instruction is MethodInsnNode && instruction.name == DIVIDE_BY_ZERO.name) {
                        trapOffsets += sites.offset(line - 1)
                    }
                }
            }
        }
        assertEquals(listOf(0x33, 0x34), trapOffsets)
    }
}
