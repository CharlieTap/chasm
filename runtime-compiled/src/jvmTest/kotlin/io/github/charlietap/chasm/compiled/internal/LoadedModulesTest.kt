package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.assertRejected
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.JvmField
import io.github.charlietap.klaas.JvmMethod
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.Klaas
import kotlin.test.Test
import kotlin.test.assertNull

class LoadedModulesTest {

    @Test
    fun `an entry class the input's loader takes from its parent is rejected before its static initialiser runs`() {

        val className = "chasm.compiled.loaded.ParentEntry"
        val parent = InitialisingClasses(listOf(className))
        val modules = LoadedModules(ParentClasses(parent), RuntimeLoadedCode(), compiledModuleReader())

        val result = modules.module(OpenedInput(ChildLoader(parent), MemoryResources(emptyMap())), className)

        assertRejected<CompiledModuleError.Malformed>("$className is already defined by the runtime's class loader", result)
        assertNull(System.getProperty("$className.initialised"))
    }

    @Test
    fun `an entry class that inherits its compiled module field is rejected before the declaring class initialises`() {

        val parentName = "chasm.compiled.loaded.ParentModule"
        val className = "chasm.compiled.loaded.InheritingEntry"
        val property = "chasm.compiled.loaded.ParentModule.initialised"
        val parentType = ClassType("Lchasm/compiled/loaded/ParentModule;")
        val parentKlass = Klaas { classFileVersion = 55 }.beginClass(parentType, access = ClassAccess.Public)
        parentKlass.addStaticField(JvmField(parentType, "COMPILED", ClassType("Lio/github/charlietap/chasm/compiled/CompiledModule;")))
        val initializer = parentKlass.beginStaticInitializer()
        initializer.const(property)
        initializer.const("true")
        initializer.invokeStatic(JvmMethod(ClassType("Ljava/lang/System;"), "setProperty", JvmType.String, JvmType.String, JvmType.String))
        initializer.instruction(Instruction.Pop)
        initializer.returnVoid()
        initializer.finish()
        val parent = DefiningLoader(parentName, parentKlass.finish(), LoadedModulesTest::class.java.classLoader)
        val entryKlass = Klaas { classFileVersion = 55 }.beginClass(ClassType("Lchasm/compiled/loaded/InheritingEntry;"), parentType, access = ClassAccess.Public)
        val input = DefiningLoader(className, entryKlass.finish(), parent)
        val modules = LoadedModules(ParentClasses(parent), RuntimeLoadedCode(), compiledModuleReader())

        val result = modules.module(OpenedInput(input, MemoryResources(emptyMap())), className)

        assertRejected<CompiledModuleError.Malformed>("class $className is not a compiled module", result)
        assertNull(System.getProperty(property))
    }

    private class DefiningLoader(
        private val className: String,
        private val bytes: ByteArray,
        parent: ClassLoader,
    ) : ClassLoader(parent) {

        override fun findClass(name: String): Class<*> {

            if (name != className) {
                throw ClassNotFoundException(name)
            }

            return defineClass(name, bytes, 0, bytes.size)
        }
    }
}
