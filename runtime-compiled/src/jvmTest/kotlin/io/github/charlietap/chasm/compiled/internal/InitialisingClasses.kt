package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.Klaas

internal class InitialisingClasses(
    private val names: List<String>,
) : ClassLoader(InitialisingClasses::class.java.classLoader) {

    override fun findClass(name: String): Class<*> {

        if (name !in names) {
            throw ClassNotFoundException(name)
        }

        val klass = Klaas { classFileVersion = 55 }.beginClass(ClassType("L${name.replace('.', '/')};"), access = ClassAccess.Public)
        val initializer = klass.beginStaticInitializer()
        initializer.const("$name.initialised")
        initializer.const("true")
        initializer.invokeStatic(JvmMethod(ClassType("Ljava/lang/System;"), "setProperty", JvmType.String, JvmType.String, JvmType.String))
        initializer.instruction(Instruction.Pop)
        initializer.returnVoid()
        initializer.finish()
        val bytes = klass.finish()

        return defineClass(name, bytes, 0, bytes.size)
    }
}

internal class ChildLoader(
    parent: ClassLoader,
) : ClassLoader(parent)
