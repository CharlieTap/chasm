package io.github.charlietap.chasm.system1.fixture

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal fun CoroutineScope.moveUntilDone(
    source: Path,
    destination: Path,
) {

    var moved = false
    while (!moved && isActive) {
        moved = try {
            SystemFileSystem.atomicMove(source, destination)
            true
        } catch (_: IOException) {
            false
        }
    }
}
