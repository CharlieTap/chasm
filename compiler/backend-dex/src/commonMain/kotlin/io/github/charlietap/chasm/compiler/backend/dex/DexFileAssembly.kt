package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.Dexter
import io.github.charlietap.dexter.DexterFileFullException

internal class DexFileAssembly(
    private val dexters: DexterFactory,
) {

    fun assemble(fragments: List<DexFragment>): List<ByteArray> {

        if (fragments.isEmpty()) {
            return emptyList()
        }

        val dexter = dexters.create()
        val files = ArrayList<ByteArray>()
        var file = dexter.beginFile()

        try {
            file = addAll(dexter, file, fragments, files)
            files += file.finish()
        } catch (failure: Throwable) {
            file.abort()
            throw failure
        }

        return files
    }

    fun <T> writeAfter(
        fragments: List<DexFragment>,
        writeClasses: (MetadataClasses) -> T,
    ): WrittenFiles<T>? {

        val dexter = dexters.create()
        val files = ArrayList<ByteArray>()
        var file = dexter.beginFile()

        try {
            file = addAll(dexter, file, fragments, files)
            val value = try {
                val value = writeClasses(FileMetadataClasses(file))
                files += file.finish()
                value
            } catch (_: DexterFileFullException) {
                file.abort()
                return null
            }
            return WrittenFiles(files, value)
        } catch (failure: Throwable) {
            file.abort()
            throw failure
        }
    }

    private fun addAll(
        dexter: Dexter,
        first: DexFile,
        fragments: List<DexFragment>,
        files: MutableList<ByteArray>,
    ): DexFile {

        var file = first
        var holds = 0
        file.reserve(fragments)
        for (fragment in fragments) {
            try {
                file.add(fragment)
            } catch (_: DexterFileFullException) {
                check(holds > 0) { "a fragment did not fit an empty file" }
                files += file.finish()
                file = dexter.beginFile()
                holds = 0
                file.add(fragment)
            }
            holds++
        }

        return file
    }
}

internal class WrittenFiles<T>(
    val files: List<ByteArray>,
    val value: T,
)

internal interface MetadataClasses {

    fun <T> write(writeClass: (DexFile) -> T): T

    fun add(fragment: DexFragment)
}

internal class FileMetadataClasses(
    private val file: DexFile,
) : MetadataClasses {

    override fun <T> write(writeClass: (DexFile) -> T): T {
        return writeClass(file)
    }

    override fun add(fragment: DexFragment) {
        file.add(fragment)
    }
}

internal class FragmentMetadataClasses(
    private val dexters: DexterFactory,
) : MetadataClasses {

    private val dexter by lazy(LazyThreadSafetyMode.NONE) { dexters.create() }

    val fragments = ArrayList<DexFragment>()

    override fun <T> write(writeClass: (DexFile) -> T): T {

        val file = dexter.beginFile()
        val result = try {
            writeClass(file)
        } catch (failure: Throwable) {
            file.abort()
            throw failure
        }
        fragments += file.detach()

        return result
    }

    override fun add(fragment: DexFragment) {
        fragments += fragment
    }
}

internal class ClassFragments<R>(
    val results: List<R>,
    val fragments: List<DexFragment>,
)

internal class ClassBoundaryFragments<T, R>(
    private val dexter: Dexter,
    private val writeClass: (DexFile, T) -> R,
) {

    private val fragments = ArrayList<DexFragment>()

    private val held = ArrayList<T>()

    private var file = dexter.beginFile()

    fun write(classes: List<T>): ClassFragments<R> {

        val results = ArrayList<R>(classes.size)
        try {
            for (written in classes) {
                results += writeOrStartFile(written)
                held += written
            }
            fragments += file.detach()
        } catch (failure: Throwable) {
            file.abort()
            throw failure
        }

        return ClassFragments(results, fragments)
    }

    private fun writeOrStartFile(written: T): R {
        try {
            return writeClass(file, written)
        } catch (full: DexterFileFullException) {
            file.abort()
            if (held.isEmpty()) {
                throw full
            }
            file = dexter.beginFile()
            held.forEach { previous -> writeClass(file, previous) }
            fragments += file.detach()
            held.clear()
            file = dexter.beginFile()
            return writeClass(file, written)
        }
    }
}
