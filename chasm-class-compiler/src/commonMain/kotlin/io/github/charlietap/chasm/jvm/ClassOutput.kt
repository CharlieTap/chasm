package io.github.charlietap.chasm.jvm

import java.nio.file.Path
import java.util.Collections

interface ClassOutput {

    fun classFile(
        className: String,
        bytes: ByteArray,
    )

    fun resource(
        path: String,
        bytes: ByteArray,
    )

    companion object {

        fun directory(path: Path): ClassOutput {
            return DirectoryClassOutput(path)
        }

        fun jar(path: Path): ClassOutput {
            return JarClassOutput(path)
        }

        fun memory(): MemoryClassOutput {
            return MemoryClassOutput()
        }
    }
}

class MemoryClassOutput internal constructor() : ClassOutput {

    private val committedClassFiles = LinkedHashMap<String, ByteArray>()
    private val committedResources = LinkedHashMap<String, ByteArray>()

    val classFiles: Map<String, ByteArray> = Collections.unmodifiableMap(committedClassFiles)

    val resources: Map<String, ByteArray> = Collections.unmodifiableMap(committedResources)

    override fun classFile(
        className: String,
        bytes: ByteArray,
    ) {
        committedClassFiles[className] = bytes
    }

    override fun resource(
        path: String,
        bytes: ByteArray,
    ) {
        committedResources[path] = bytes
    }
}
