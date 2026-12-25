package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.openPreopen
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal expect val directoryOpeners: List<(path: Path) -> Directory>

internal fun directoryTest(test: (directory: Directory, path: Path) -> Unit) {
    for (open in directoryOpeners) {
        withTemporaryDirectory { temporary ->

            val path = Path(temporary, "base")
            SystemFileSystem.createDirectories(path)

            val directory = open(path)
            test(directory, path)
            val _ = directory.close()
        }
    }
}

internal fun openedDirectory(path: Path): Directory {
    return when (val opened = openPreopen(PreopenDirectory(path.toString(), "/"))) {
        is Value -> opened.value
        is Errno -> error("$path does not open: $opened")
    }
}

internal fun Directory.entryNames(): Map<String, Filetype> {

    val entries = LinkedHashMap<String, Filetype>()
    val errno = readEntries(cookie = 0) { _, _, type, name ->
        entries[name] = type
        true
    }
    check(errno == Errno.SUCCESS) { "listing failed: $errno" }

    return entries - listOf(".", "..")
}

internal fun Directory.deleteEntries() {
    for ((name, type) in entryNames()) {
        if (type == Filetype.DIRECTORY) {
            val child = openDirectory(name)
            if (child is Value) {
                child.value.deleteEntries()
                val _ = child.value.close()
            }
            val _ = removeDirectory(name)
        } else {
            val _ = unlink(name)
        }
    }
}

internal fun Directory.reopened(): Directory {
    return when (val opened = openDirectory(".")) {
        is Value -> opened.value
        is Errno -> error("the directory does not open again: $opened")
    }
}
