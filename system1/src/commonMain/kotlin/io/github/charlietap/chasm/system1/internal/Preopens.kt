package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.path.pathParts

internal fun guestPathError(preopens: List<PreopenDirectory>): PreopenError? {

    val used = HashSet<List<String>>()
    for (preopen in preopens) {
        val parts = pathParts(preopen.guestPath)
        val problem = when {
            preopen.guestPath.isEmpty() -> "guestPath is empty: pass / to give the guest the folder as its root"
            ".." in parts -> "guestPath ${preopen.guestPath} has a .. part"
            !used.add(parts) -> "guest path ${preopen.guestPath} is already used by an earlier preopen: give each preopen its own guestPath"
            else -> null
        }
        if (problem != null) {
            return preopenError(preopen, problem)
        }
    }

    return null
}

internal fun insertPreopen(
    table: DescriptorTable,
    preopen: PreopenDirectory,
    opened: Outcome<Directory>,
): PreopenError? {
    return when (opened) {
        is Value -> {
            val entry = DescriptorEntry(
                descriptor = opened.value,
                canRead = true,
                canWrite = !preopen.readOnly,
                readOnly = preopen.readOnly,
                guestPath = preopen.guestPath.encodeToByteArray(),
            )
            val _ = table.insert(entry)
            null
        }
        is Errno -> preopenError(preopen, opened.name.lowercase())
    }
}

internal fun preopenError(
    preopen: PreopenDirectory,
    problem: String,
): PreopenError {
    return PreopenError.Unavailable(preopen, "cannot open ${preopen.hostPath}: $problem")
}
