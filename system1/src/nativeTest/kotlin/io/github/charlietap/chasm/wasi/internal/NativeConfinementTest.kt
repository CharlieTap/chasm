package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.createDirectoryLink
import io.github.charlietap.chasm.system1.fixture.moveUntilDone
import io.github.charlietap.chasm.system1.fixture.openedDirectory
import io.github.charlietap.chasm.system1.fixture.withTemporaryDirectory
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.wasi.internal.path.PathResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class NativeConfinementTest {

    @Test
    fun `a host link to a directory is reported and never entered`() = withTemporaryDirectory { temporary ->

        val outside = Path(temporary, "outside")
        val inside = Path(temporary, "inside")
        SystemFileSystem.createDirectories(outside)
        SystemFileSystem.createDirectories(inside)
        Path(outside, "secret").writeBytes(ByteArray(7))
        assertTrue(createDirectoryLink(Path(inside, "door"), outside))
        val base = openedDirectory(inside)
        val stat = Stat()

        assertEquals(Errno.LOOP, base.openDirectory("door"))
        assertEquals(Errno.LOOP, base.open("door", OpenFlags.DIRECTORY, 0, canRead = true, canWrite = false))
        assertEquals(Errno.EXIST, base.createDirectory("door"))
        assertEquals(Errno.NOTDIR, base.removeDirectory("door"))
        assertEquals(Errno.SUCCESS, base.stat("door", stat))
        assertEquals(Filetype.SYMBOLIC_LINK, stat.type)

        val outcome = PathResolver(maxExpansions = 40).resolve(base, "door/secret", followLast = true) { _, _, _ -> Value(Unit) }
        assertEquals(Errno.PERM, outcome)

        assertEquals(Errno.SUCCESS, base.unlink("door"))
        assertTrue(SystemFileSystem.exists(Path(outside, "secret")))
        val _ = base.close()
    }

    @Test
    fun `a walk stays inside while a directory is swapped for a link`() = withTemporaryDirectory { temporary ->
        runBlocking {

            val outside = Path(temporary, "outside")
            val inside = Path(temporary, "inside")
            val real = Path(inside, "real")
            val outsideLink = Path(inside, "outside link")
            val parked = Path(inside, "parked")
            SystemFileSystem.createDirectories(outside)
            SystemFileSystem.createDirectories(real)
            Path(outside, "secret").writeBytes(ByteArray(7))
            Path(real, "secret").writeBytes(ByteArray(1))
            assertTrue(createDirectoryLink(outsideLink, outside))
            val base = openedDirectory(inside)
            val resolver = PathResolver(maxExpansions = 40)

            val mover = launch(Dispatchers.Default) {
                while (isActive) {
                    moveUntilDone(real, parked)
                    moveUntilDone(outsideLink, real)
                    moveUntilDone(real, outsideLink)
                    moveUntilDone(parked, real)
                }
            }
            val seen = mutableSetOf<Outcome<Long>>()
            val stat = Stat()
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow() < 1.seconds) {
                seen += resolver.resolve(base, "real/secret", followLast = true) { directory, name, _ ->
                    when (val errno = directory.stat(name, stat)) {
                        Errno.SUCCESS -> Value(stat.size)
                        else -> errno
                    }
                }
            }
            mover.cancelAndJoin()
            val _ = base.close()

            assertFalse(Value(7L) in seen, "$seen")
            assertTrue(Value(1L) in seen && Errno.PERM in seen, "$seen")
        }
    }
}
