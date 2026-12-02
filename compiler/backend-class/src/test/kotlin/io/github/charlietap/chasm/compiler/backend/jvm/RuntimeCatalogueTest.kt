package io.github.charlietap.chasm.compiler.backend.jvm

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.compiler.backend.analysis.runtimeCatalogue
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import kotlin.test.Test
import kotlin.test.assertEquals

class RuntimeCatalogueTest {

    @Test
    fun `generated code names no runtime member outside the runtime catalogue`() {

        val catalogue = runtimeCatalogue()
        val methods = (catalogue.methods + catalogue.constructors).map { method -> "${method.owner}->${method.name}${method.descriptor}" }.toSet()
        val fields = catalogue.fields.map { field -> "${field.owner}->${field.name}:${field.descriptor}" }.toSet()
        val unlisted = sortedSetOf<String>()

        for (name in FIXTURES) {
            for (options in OPTIONS) {
                val module = decodeModule(fixture(name))
                val code = ModuleCompiler(module).getOrThrow { error -> IllegalStateException(error.toString()) }
                val generated = lowerModule(module, code, options).generated()
                val generatedOwners = generated.classes.keys.map { internal -> "L$internal;" }.toSet()

                generated.classes.values.forEach { bytes ->
                    val node = ClassNode().also { node -> ClassReader(bytes).accept(node, 0) }
                    node.methods.flatMap { method -> method.instructions.toArray().asList() }.forEach { instruction ->
                        when (instruction) {
                            is MethodInsnNode -> {
                                val owner = Type.getObjectType(instruction.owner).descriptor
                                val member = "$owner->${instruction.name}${instruction.desc}"
                                if (owner.startsWith(CHASM) && owner !in generatedOwners && member !in methods && !catalogue.exposes(owner)) {
                                    unlisted += member
                                }
                            }
                            is FieldInsnNode -> {
                                val owner = Type.getObjectType(instruction.owner).descriptor
                                val member = "$owner->${instruction.name}:${instruction.desc}"
                                if (owner.startsWith(CHASM) && owner !in generatedOwners && member !in fields && !catalogue.exposes(owner)) {
                                    unlisted += member
                                }
                            }
                        }
                    }
                }
            }
        }

        assertEquals(emptyList(), unlisted.toList())
    }

    private companion object {
        const val CHASM = "Lio/github/charlietap/chasm/"
        val FIXTURES = listOf("managed_lowering", "call_effects", "constants", "control", "declarations", "deep_types", "huge", "limited_constants", "memory", "result_lanes", "scalar")
        val OPTIONS = listOf(
            JvmOptions(),
            JvmOptions(
                runtime = RuntimeConfig(stacktraces = true, limits = Limits(memory = MemoryLimits(gcHeap = 16.MB))),
                memory = MemoryLowering.UNSAFE,
            ),
        )
    }
}
