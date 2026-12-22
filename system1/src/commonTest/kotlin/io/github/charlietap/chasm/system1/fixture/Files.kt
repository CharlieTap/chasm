package io.github.charlietap.chasm.system1.fixture

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random

internal inline fun <T> withTemporaryDirectory(operation: (directory: Path) -> T): T {

    val created = Path(SystemTemporaryDirectory, "system1-${Random.nextLong().toHexString()}")
    SystemFileSystem.createDirectories(created)
    val directory = SystemFileSystem.resolve(created)

    return try {
        operation(directory)
    } finally {
        val opened = openedDirectory(directory)
        opened.deleteEntries()
        val _ = opened.close()
        SystemFileSystem.delete(directory)
    }
}

internal fun Path.readBytes(): ByteArray {
    return SystemFileSystem.source(this).buffered().use { source -> source.readByteArray() }
}

internal fun Path.writeBytes(bytes: ByteArray) {
    SystemFileSystem.sink(this).buffered().use { sink -> sink.write(bytes) }
}

internal fun Path.copyTree(target: Path) {
    if (SystemFileSystem.metadataOrNull(this)?.isDirectory == true) {
        SystemFileSystem.createDirectories(target)
        SystemFileSystem.list(this).forEach { child -> child.copyTree(Path(target, child.name)) }
    } else {
        target.writeBytes(readBytes())
    }
}
