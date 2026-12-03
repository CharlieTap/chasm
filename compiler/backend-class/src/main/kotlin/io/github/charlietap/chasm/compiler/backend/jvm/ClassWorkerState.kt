package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.lower.StoreCandidates
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.ClassFragment
import io.github.charlietap.klaas.FragmentBuilder
import io.github.charlietap.klaas.Klaas

internal class ClassWorkerState(
    val context: ClassModuleContext,
) {
    val symbols = ClassSymbols()
    val storeCandidates = StoreCandidates()
    private val methods = Klaas { classFileVersion = CLASS_FILE_VERSION }
    private val chunks = Klaas { classFileVersion = CLASS_FILE_VERSION }

    private var methodsClass: OpenClass? = null
    private var chunksClass: OpenClass? = null
    private var chunksFragment: FragmentBuilder? = null

    val openOwner: String?
        get() {
            return chunksClass?.owner ?: methodsClass?.owner
        }

    fun beginMethodsClass(owner: String): ClassBuilder {
        val klass = context.beginMethodsClass(methods, symbols, owner, ClassAccess.PublicFinal)
        methodsClass = OpenClass(klass, owner)
        return klass
    }

    fun finishMethodsClass(): ByteArray {
        val bytes = checkNotNull(methodsClass).builder.finish()
        methodsClass = null
        return bytes
    }

    fun beginChunksClass(owner: String): ClassBuilder {
        val klass = context.beginMethodsClass(chunks, symbols, owner, ClassAccess.PackageFinal)
        chunksClass = OpenClass(klass, owner)
        return klass
    }

    fun finishChunksClass(): ByteArray {
        val bytes = checkNotNull(chunksClass).builder.finish()
        chunksClass = null
        return bytes
    }

    fun beginChunksFragment(): FragmentBuilder {
        val fragment = chunks.beginFragment()
        chunksFragment = fragment
        return fragment
    }

    fun detachChunksFragment(): ClassFragment {
        val fragment = checkNotNull(chunksFragment).detach()
        chunksFragment = null
        return fragment
    }

    fun abortChunksFragment() {
        chunksFragment?.abort()
        chunksFragment = null
    }

    fun abortChunks() {
        chunksClass?.builder?.abort()
        abortChunksFragment()
        chunksClass = null
    }

    fun abortOpen() {
        abortChunks()
        methodsClass?.builder?.abort()
        methodsClass = null
    }

    private class OpenClass(
        val builder: ClassBuilder,
        val owner: String,
    )
}
