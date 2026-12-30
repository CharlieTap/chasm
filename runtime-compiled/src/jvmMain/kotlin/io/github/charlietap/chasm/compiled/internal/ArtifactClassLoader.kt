package io.github.charlietap.chasm.compiled.internal

import java.io.IOException
import java.security.CodeSource
import java.security.ProtectionDomain

internal class ArtifactClassLoader(
    private val className: String,
    private val classes: ClassSource,
    codeSource: CodeSource?,
    parent: ClassLoader,
) : ClassLoader(parent) {

    private val nestedPrefix = "$className$"

    private val protectionDomain = codeSource?.let { origin -> ProtectionDomain(origin, null, this, null) }

    override fun loadClass(
        name: String,
        resolve: Boolean,
    ): Class<*> {

        if (name != className && !name.startsWith(nestedPrefix)) {
            return super.loadClass(name, resolve)
        }

        synchronized(getClassLoadingLock(name)) {
            val loaded = findLoadedClass(name) ?: findClass(name)
            if (resolve) {
                resolveClass(loaded)
            }
            return loaded
        }
    }

    override fun findClass(name: String): Class<*> {

        val bytes = try {
            classes.classFile(name)
        } catch (failure: IOException) {
            throw ClassNotFoundException(name, failure)
        } ?: throw ClassNotFoundException(name)

        return defineClass(name, bytes, 0, bytes.size, protectionDomain)
    }
}
