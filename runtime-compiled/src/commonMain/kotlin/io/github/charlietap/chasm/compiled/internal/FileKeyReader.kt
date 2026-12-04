package io.github.charlietap.chasm.compiled.internal

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

internal interface FileKeyReader {

    fun key(path: Path): Any?
}

internal class AttributeFileKeyReader : FileKeyReader {

    override fun key(path: Path): Any? {
        return Files.readAttributes(path, BasicFileAttributes::class.java).fileKey()
    }
}
