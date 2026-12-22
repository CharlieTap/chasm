package io.github.charlietap.chasm.wasi.internal

import com.sun.management.UnixOperatingSystemMXBean
import io.github.charlietap.chasm.system1.fixture.entryNames
import io.github.charlietap.chasm.system1.fixture.openedDirectory
import io.github.charlietap.chasm.system1.fixture.withTemporaryDirectory
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import kotlinx.io.files.Path
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DirectoryHandleTest {

    @Test
    fun `a held directory stays the same one after its name moves on`() = withTemporaryDirectory { path ->

        val base = openedDirectory(path)
        val _ = base.createDirectory("directory")
        val held = assertIs<Value<Directory>>(base.openDirectory("directory")).value
        val _ = base.rename("directory", base, "moved")
        val _ = base.createDirectory("directory")
        Path(path, "directory", "new").writeBytes(byteArrayOf(1))
        Path(path, "moved", "old").writeBytes(byteArrayOf(1))

        assertEquals(setOf("old"), held.entryNames().keys)

        val _ = held.close()
        val _ = base.close()
    }

    @Test
    fun `closing every directory leaves no file open`() = withTemporaryDirectory { path ->

        val system = ManagementFactory.getOperatingSystemMXBean() as? UnixOperatingSystemMXBean ?: return@withTemporaryDirectory
        val before = system.openFileDescriptorCount

        repeat(3) {

            val base = openedDirectory(path)
            for (name in listOf("first", "second", "first")) {
                val _ = base.createDirectory(name)
                val child = assertIs<Value<Directory>>(base.openDirectory(name)).value
                val _ = child.createDirectory("nested")
                val nested = assertIs<Value<Directory>>(child.openDirectory("nested")).value
                val _ = child.close()
                val _ = nested.close()
            }
            val _ = base.close()
        }

        assertEquals(before, system.openFileDescriptorCount)
    }
}
