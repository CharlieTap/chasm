package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import kotlinx.cinterop.convert
import kotlinx.io.files.Path
import platform.posix.chmod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PosixDirectoryTest {

    @Test
    fun `a directory that can only be searched is walked through`() = directoryTest { base, path ->

        val _ = base.createDirectory("search")
        Path(path, "search", "file").writeBytes(byteArrayOf(1))
        val directory = Path(path, "search").toString()
        assertEquals(0, chmod(directory, "111".toInt(radix = 8).convert()))

        val outcome = base.openDirectory("search")
        val _ = chmod(directory, "700".toInt(radix = 8).convert())

        val search = assertIs<Value<Directory>>(outcome).value
        assertEquals(Errno.SUCCESS, search.stat("file", Stat()))
        val _ = search.close()
    }
}
