package io.github.charlietap.chasm.compiled.internal

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNull

class FileCodeSourcesTest {

    private val directory: Path = Files.createTempDirectory("file-code-sources")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a path on another file system has no code source`() {

        val archive = directory.resolve("classes.zip")
        ZipOutputStream(Files.newOutputStream(archive)).use { zip ->
            zip.putNextEntry(ZipEntry("classes/"))
            zip.closeEntry()
        }

        val source = FileSystems.newFileSystem(archive).use { files -> FileCodeSources().source(files.getPath("classes")) }

        assertNull(source)
    }
}
