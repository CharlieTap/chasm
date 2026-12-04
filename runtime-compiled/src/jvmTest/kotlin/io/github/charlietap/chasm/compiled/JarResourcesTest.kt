package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.internal.ByteArrayDataReader
import io.github.charlietap.chasm.compiled.internal.JarResources
import io.github.charlietap.chasm.compiled.internal.MappedReader
import io.github.charlietap.chasm.compiled.internal.StoredEntryMapper
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class JarResourcesTest {

    @Test
    fun `a stored entry is mapped and read in any order`() {

        val bytes = ByteArray(4096) { index -> (index * 31).toByte() }
        val file = Files.createTempFile("stored", ".jar")
        JarOutputStream(Files.newOutputStream(file)).use { output ->
            val entry = JarEntry("module/Main.chasmmodule")
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = CRC32().also { crc -> crc.update(bytes) }.value
            output.putNextEntry(entry)
            output.write(bytes)
            output.closeEntry()
        }

        JarFile(file.toFile()).use { jar ->
            FileChannel.open(file, StandardOpenOption.READ).use { archive ->
                assertNotNull(JarResources(jar, archive, StoredEntryMapper()).data("module/Main.chasmmodule")).open().use { reader ->
                    assertIs<MappedReader>(reader)
                    assertEquals(4096L, reader.length)
                    assertContentEquals(bytes.copyOfRange(1000, 1100), reader.read(1000, 100))
                    assertContentEquals(bytes.copyOfRange(10, 20), reader.read(10, 10))
                }
            }
        }

        Files.delete(file)
    }

    @Test
    fun `a compressed entry is loaded once and read in any order`() {

        val bytes = ByteArray(4096) { index -> (index * 31).toByte() }
        val file = Files.createTempFile("compressed", ".jar")
        JarOutputStream(Files.newOutputStream(file)).use { output ->
            output.putNextEntry(JarEntry("module/Main.chasmmodule"))
            output.write(bytes)
            output.closeEntry()
        }

        JarFile(file.toFile()).use { jar ->
            FileChannel.open(file, StandardOpenOption.READ).use { archive ->
                assertNotNull(JarResources(jar, archive, StoredEntryMapper()).data("module/Main.chasmmodule")).open().use { reader ->
                    assertIs<ByteArrayDataReader>(reader)
                    assertEquals(4096L, reader.length)
                    assertContentEquals(bytes.copyOfRange(1000, 1100), reader.read(1000, 100))
                    assertContentEquals(bytes.copyOfRange(10, 20), reader.read(10, 10))
                }
            }
        }

        Files.delete(file)
    }

    @Test
    fun `a jar replaced by rename after it was opened still serves the bytes it was opened with`() {

        val opened = ByteArray(4096) { index -> (index * 31).toByte() }
        val replacing = ByteArray(4096) { index -> (index * 7).toByte() }
        val file = Files.createTempFile("generation", ".jar")
        val replacement = Files.createTempFile("generation", ".jar")
        JarOutputStream(Files.newOutputStream(file)).use { output ->
            val entry = JarEntry("module/Main.chasmmodule")
            entry.method = ZipEntry.STORED
            entry.size = opened.size.toLong()
            entry.compressedSize = opened.size.toLong()
            entry.crc = CRC32().also { crc -> crc.update(opened) }.value
            output.putNextEntry(entry)
            output.write(opened)
            output.closeEntry()
        }
        JarOutputStream(Files.newOutputStream(replacement)).use { output ->
            val entry = JarEntry("module/Main.chasmmodule")
            entry.method = ZipEntry.STORED
            entry.size = replacing.size.toLong()
            entry.compressedSize = replacing.size.toLong()
            entry.crc = CRC32().also { crc -> crc.update(replacing) }.value
            output.putNextEntry(entry)
            output.write(replacing)
            output.closeEntry()
        }

        JarFile(file.toFile()).use { jar ->
            FileChannel.open(file, StandardOpenOption.READ).use { archive ->
                val resources = JarResources(jar, archive, StoredEntryMapper())
                Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

                assertNotNull(resources.data("module/Main.chasmmodule")).open().use { reader ->
                    assertIs<MappedReader>(reader)
                    assertContentEquals(opened, reader.read(0, 4096))
                }
            }
        }

        Files.delete(file)
    }

    @Test
    fun `every reader of one entry shares the same source`() {

        val bytes = ByteArray(64) { index -> index.toByte() }
        val file = Files.createTempFile("shared", ".jar")
        JarOutputStream(Files.newOutputStream(file)).use { output ->
            output.putNextEntry(JarEntry("module/Main.chasmmodule"))
            output.write(bytes)
            output.closeEntry()
        }

        JarFile(file.toFile()).use { jar ->
            FileChannel.open(file, StandardOpenOption.READ).use { archive ->
                val resources = JarResources(jar, archive, StoredEntryMapper())
                assertSame(resources.data("module/Main.chasmmodule"), resources.data("module/Main.chasmmodule"))
            }
        }

        Files.delete(file)
    }
}
