package io.github.charlietap.chasm.wasi.internal.path

import io.github.charlietap.chasm.system1.fixture.FakeDirectory
import io.github.charlietap.chasm.system1.fixture.fakeDirectory
import io.github.charlietap.chasm.system1.fixture.fakeFile
import io.github.charlietap.chasm.system1.fixture.fakeLink
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Value
import kotlin.test.Test
import kotlin.test.assertEquals

class PathResolverTest {

    @Test
    fun `the operation gets the directory that holds the last name`() {

        val inner = fakeDirectory("file" to fakeFile())
        val base = fakeDirectory("a" to fakeDirectory("b" to inner))

        val outcome = PathResolver(maxExpansions = 40).resolve(base, "a/./b//file", followLast = true) { directory, name, _ ->
            Value(directory === inner && name == "file")
        }

        assertEquals(Value(true), outcome)
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `a path that names a directory by its form must be a directory`() {

        val base = fakeDirectory("a" to fakeDirectory("b" to fakeDirectory()))
        val paths = listOf("a", "a/", "a/.", "a/b/..", ".", "./")

        val resolved = paths.map { path ->
            PathResolver(maxExpansions = 40).resolve(base, path, followLast = true) { _, name, mustBeDirectory ->
                Value(name to mustBeDirectory)
            }
        }

        val expected = listOf("a" to false, "a" to true, "a" to true, "." to false, "." to true, "." to true)
        assertEquals<List<Any>>(expected.map(::Value), resolved)
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `a path that leaves the base is refused`() {

        val base = fakeDirectory("a" to fakeDirectory("up" to fakeLink("../../secret"), "root" to fakeLink("/etc")))
        val paths = listOf("..", "a/../..", "a/../../a", "/a", "a/up", "a/root", "a/up/file", "a/root/file")

        val outcomes = paths.map { path ->
            PathResolver(maxExpansions = 40).resolve(base, path, followLast = true) { directory, name, _ ->
                directory.open(name, openFlags = 0, descriptorFlags = 0, canRead = true, canWrite = false)
            }
        }

        assertEquals<List<Any>>(paths.map { Errno.PERM }, outcomes)
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `a malformed path is refused before anything is opened`() {

        val base = fakeDirectory("a" to fakeFile())

        val outcomes = listOf("", "a\u0000b").map { path ->
            PathResolver(maxExpansions = 40).resolve(base, path, followLast = true) { _, _, _ -> Value(Unit) }
        }

        assertEquals<List<Any>>(listOf(Errno.NOENT, Errno.INVAL), outcomes)
    }

    @Test
    fun `a link in the middle is followed even when the last name is not`() {

        val target = fakeDirectory("file" to fakeFile())
        val base = fakeDirectory("a" to fakeDirectory("link" to fakeLink("../b")), "b" to target)

        val outcome = PathResolver(maxExpansions = 40).resolve(base, "a/link/file", followLast = false) { directory, name, _ ->
            Value(directory === target && name == "file")
        }

        assertEquals(Value(true), outcome)
        assertEquals(0, base.openHandles)
    }

    @Test
    fun `a link as the last name is followed only when asked`() {

        val base = fakeDirectory("link" to fakeLink("file"), "file" to fakeFile("content"))
        val resolver = PathResolver(maxExpansions = 40)

        val followed = resolver.resolve(base, "link", followLast = true) { directory, name, _ ->
            directory.open(name, openFlags = 0, descriptorFlags = 0, canRead = true, canWrite = false)
        }
        val kept = resolver.resolve(base, "link", followLast = false) { directory, name, _ ->
            directory.open(name, openFlags = 0, descriptorFlags = 0, canRead = true, canWrite = false)
        }

        assertEquals<Any>(Value(base.children["file"]), followed)
        assertEquals(Errno.LOOP, kept)
        assertEquals(1, base.openHandles)
    }

    @Test
    fun `a trailing slash follows the last link and asks for a directory`() {

        val base = fakeDirectory("link" to fakeLink("a"), "slashed" to fakeLink("a/"), "a" to fakeDirectory())
        val resolver = PathResolver(maxExpansions = 40)

        val outcomes = listOf("link/" to false, "slashed" to true).map { (path, followLast) ->
            resolver.resolve(base, path, followLast) { directory, name, mustBeDirectory ->
                when (directory.readLink(name)) {
                    is Value -> Errno.LOOP
                    is Errno -> Value(name to mustBeDirectory)
                }
            }
        }

        assertEquals<List<Any>>(listOf(Value("a" to true), Value("a" to true)), outcomes)
    }

    @Test
    fun `forty links are followed and one more is a loop`() {

        val chain = (1..41).associate { index -> "link$index" to fakeLink("link${index - 1}") }
        val base = FakeDirectory((chain + ("link0" to fakeFile())).toMutableMap())
        val resolver = PathResolver(maxExpansions = 40)

        val outcomes = listOf("link40", "link41").map { path ->
            resolver.resolve(base, path, followLast = true) { directory, name, _ ->
                directory.open(name, openFlags = 0, descriptorFlags = 0, canRead = true, canWrite = false)
            }
        }

        assertEquals<List<Any>>(listOf(Value(base.children.getValue("link0")), Errno.LOOP), outcomes)
    }

    @Test
    fun `a file or a missing name in the middle fails and closes what was opened`() {

        val base = fakeDirectory("a" to fakeDirectory("file" to fakeFile()))

        val outcomes = listOf("a/file/b", "a/missing/b", "a/file/..").map { path ->
            PathResolver(maxExpansions = 40).resolve(base, path, followLast = true) { _, _, _ -> Value(Unit) }
        }

        assertEquals<List<Any>>(listOf(Errno.NOTDIR, Errno.NOENT, Errno.NOTDIR), outcomes)
        assertEquals(0, base.openHandles)
    }
}
