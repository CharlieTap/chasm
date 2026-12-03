package io.github.charlietap.klaas

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.lang.invoke.MethodHandles

internal fun load(bytes: ByteArray): Class<*> {
    val loader = object : ClassLoader(Klaas::class.java.classLoader) {
        fun define(): Class<*> {
            return defineClass(null, bytes, 0, bytes.size)
        }
    }
    val defined = loader.define()
    MethodHandles.lookup().`in`(defined)
    return Class.forName(defined.name, true, loader)
}

internal fun call(
    bytes: ByteArray,
    name: String,
    vararg arguments: Any?,
): Any? {
    val method = load(bytes).declaredMethods.single { candidate -> candidate.name == name }
    method.isAccessible = true
    return method.invoke(null, *arguments)
}

internal fun lineNumbers(
    bytes: ByteArray,
    method: String,
): List<Pair<Int, Int>> {

    val lines = ArrayList<Pair<Int, Int>>()
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9, ClassWriter(0)) {
            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                val writer = super.visitMethod(access, name, descriptor, signature, exceptions)
                if (name != method) {
                    return writer
                }
                return object : MethodVisitor(Opcodes.ASM9, writer) {
                    override fun visitLineNumber(
                        line: Int,
                        start: Label,
                    ) {
                        super.visitLineNumber(line, start)
                        lines.add(Pair(start.offset, line))
                    }
                }
            }
        },
        0,
    )

    return lines
}
