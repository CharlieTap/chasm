package io.github.charlietap.klaas

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private val METHOD_DESCRIPTORS = List(256) { index ->
    val returns = if (index < 128) "V" else "I"
    "(" + "I".repeat(index % 128) + ")" + returns
}

private fun memberCounts(bytes: ByteArray): Pair<Int, Int> {

    var fields = 0
    var methods = 0
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitField(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                value: Any?,
            ): FieldVisitor? {
                fields++
                return null
            }

            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                methods++
                return null
            }
        },
        ClassReader.SKIP_CODE,
    )

    return Pair(fields, methods)
}

class ClassFullTest {

    @Test
    fun `a class with a source file can always finish after a refused add`() {

        val klass = Klaas().beginClass(OWNER, sourceFile = "Generated.kt")
        fill(klass, free = 0)

        assertFailsWith<KlaasClassFullException> { klass.beginStaticMethod(JvmMethod(OWNER, "more", JvmType.Void)) }
        assertFailsWith<KlaasClassFullException> { klass.addStaticField(JvmField(OWNER, "more", JvmType.Int)) }
        val bytes = klass.finish()

        var sourceFile: String? = null
        ClassReader(bytes).accept(
            object : ClassVisitor(Opcodes.ASM9) {
                override fun visitSource(
                    source: String?,
                    debug: String?,
                ) {
                    sourceFile = source
                }
            },
            ClassReader.SKIP_CODE,
        )
        assertEquals("Generated.kt", sourceFile)
        load(bytes)
    }

    @Test
    fun `the 65536th method is refused`() {

        val klass = Klaas().beginClass(OWNER)
        var added = 0
        outer@ for (name in 0 until 256) {
            for (descriptor in METHOD_DESCRIPTORS) {
                if (added == 65535) {
                    break@outer
                }
                klass.addAbstractMethod(JvmMethod.of(OWNER, "m$name", descriptor))
                added++
            }
        }

        val fragment = Klaas().beginFragment()
        fragment.returning("late")
        val late = fragment.detach()
        val constants = klass.constantCount

        assertFailsWith<KlaasClassFullException> { klass.addAbstractMethod(JvmMethod.of(OWNER, "m255", "()V")) }
        assertFailsWith<KlaasClassFullException> { klass.beginStaticMethod(JvmMethod(OWNER, "late", JvmType.Void)) }
        assertFailsWith<KlaasClassFullException> { klass.add(late) }
        assertEquals(constants, klass.constantCount)
        assertEquals(65535, memberCounts(klass.finish()).second)
    }

    @Test
    fun `the 65536th field is refused`() {

        val types = ArrayList<ValueType>()
        var type: ValueType = JvmType.Int
        repeat(256) { _ ->
            types.add(type)
            type = type.array()
        }

        val klass = Klaas().beginClass(OWNER)
        var added = 0
        outer@ for (name in 0 until 256) {
            for (fieldType in types) {
                if (added == 65535) {
                    break@outer
                }
                klass.addStaticField(JvmField(OWNER, "f$name", fieldType))
                added++
            }
        }

        val fragment = Klaas().beginFragment()
        fragment.addStaticField(JvmField(OWNER, "late", JvmType.Int))
        val late = fragment.detach()
        val constants = klass.constantCount

        assertFailsWith<KlaasClassFullException> { klass.addStaticField(JvmField(OWNER, "late", JvmType.Int)) }
        assertFailsWith<KlaasClassFullException> { klass.add(late) }
        assertEquals(constants, klass.constantCount)
        assertEquals(65535, memberCounts(klass.finish()).first)
    }
}
