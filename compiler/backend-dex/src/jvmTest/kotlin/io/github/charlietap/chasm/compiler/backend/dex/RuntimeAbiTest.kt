package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.analysis.runtimeCatalogue
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuntimeAbiTest {

    @Test
    fun `every runtime method generated code calls exists`() {
        val missing = FIXTURES.flatMap { name -> runtimeMethods(generatedDex(name)) }
            .toSortedSet()
            .filterNot(::methodExists)

        assertEquals(emptyList(), missing)
    }

    @Test
    fun `every runtime field generated code reads exists`() {
        val missing = FIXTURES.flatMap { name -> runtimeFields(generatedDex(name)) }
            .toSortedSet()
            .filterNot(::fieldExists)

        assertEquals(emptyList(), missing)
    }

    @Test
    fun `generated code names no runtime member outside the runtime catalogue`() {

        val catalogue = runtimeCatalogue()
        val methods = (catalogue.methods + catalogue.constructors).map { method -> RuntimeMember(method.owner, method.name, method.descriptor) }.toSet()
        val fields = catalogue.fields.map { field -> RuntimeMember(field.owner, field.name, field.descriptor) }.toSet()
        val generated = FIXTURES.map(::generatedDex)

        val unlisted = generated.flatMap(::runtimeMethods).filter { member -> member.owner.startsWith(CHASM) && member !in methods && !catalogue.exposes(member.owner) } +
            generated.flatMap(::runtimeFields).filter { member -> member.owner.startsWith(CHASM) && member !in fields && !catalogue.exposes(member.owner) }

        assertEquals(emptyList(), unlisted.toSortedSet().toList())
    }

    @Test
    fun `limited constant initializers call the installation's charges`() {

        val methods = runtimeMethods(generate(decodeModule(fixture("gc_constants")), TRACED_WITH_HEAP_LIMIT).dex)

        assertTrue(RuntimeMember(CODE_INSTALLATION, "chargeAllocation", "(J)V") in methods)
        assertTrue(RuntimeMember(CODE_INSTALLATION, "chargeArray", "(II)V") in methods)
    }

    private fun generatedDex(
        name: String,
    ): List<ByteArray> {

        val module = decodeModule(fixture(name))

        return generate(module, DexOptions()).dex + generate(module, TRACED_WITH_HEAP_LIMIT).dex + generate(module, UNSAFE_MEMORY).dex
    }

    private fun methodExists(
        reference: RuntimeMember,
    ): Boolean {
        val owner = runtimeClass(reference.owner) ?: return false
        if (reference.name == "<init>") {
            return owner.declaredConstructors.any { constructor -> descriptor(constructor.parameterTypes, Void.TYPE) == reference.descriptor }
        }
        return hierarchy(owner).any { type ->
            type.declaredMethods.any { method ->
                method.name == reference.name && descriptor(method.parameterTypes, method.returnType) == reference.descriptor
            }
        }
    }

    private fun fieldExists(
        reference: RuntimeMember,
    ): Boolean {
        val owner = runtimeClass(reference.owner) ?: return false
        return hierarchy(owner).any { type ->
            type.declaredFields.any { field -> field.name == reference.name && typeDescriptor(field.type) == reference.descriptor }
        }
    }

    private fun runtimeClass(
        descriptor: String,
    ): Class<*>? = try {
        Class.forName(descriptor.removePrefix("L").removeSuffix(";").replace('/', '.'), false, javaClass.classLoader)
    } catch (_: ClassNotFoundException) {
        null
    }

    private fun hierarchy(
        type: Class<*>,
    ): Sequence<Class<*>> = generateSequence(type) { it.superclass } + type.interfaces.asSequence()

    private fun descriptor(
        parameters: Array<Class<*>>,
        returns: Class<*>,
    ): String = parameters.joinToString("", "(", ")") { typeDescriptor(it) } + typeDescriptor(returns)

    private fun typeDescriptor(
        type: Class<*>,
    ): String = when {
        type == Void.TYPE -> "V"
        type == Integer.TYPE -> "I"
        type == java.lang.Long.TYPE -> "J"
        type == java.lang.Float.TYPE -> "F"
        type == java.lang.Double.TYPE -> "D"
        type == java.lang.Boolean.TYPE -> "Z"
        type == java.lang.Byte.TYPE -> "B"
        type == java.lang.Short.TYPE -> "S"
        type == Character.TYPE -> "C"
        type.isArray -> "[" + typeDescriptor(type.componentType)
        else -> "L" + type.name.replace('.', '/') + ";"
    }

    private companion object {
        const val CHASM = "Lio/github/charlietap/chasm/"
        val FIXTURES = listOf("scalar", "control", "memory", "calls", "bridges", "reference_flow", "gc", "gc_types", "gc_constants", "struct_accessors", "eh", "tail", "wide", "bench_gc", "bench")
        val UNSAFE_MEMORY = DexOptions(byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET)
    }
}
