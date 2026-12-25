package io.github.charlietap.chasm.wasi.internal.path

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory

internal const val MAX_LINK_EXPANSIONS = 40

internal class PathResolver(
    private val maxExpansions: Int,
) {

    inline fun <T> resolve(
        base: Directory,
        path: String,
        followLast: Boolean,
        operation: (directory: Directory, name: String, mustBeDirectory: Boolean) -> Outcome<T>,
    ): Outcome<T> {

        when {
            path.isEmpty() -> return Errno.NOENT
            path.contains('\u0000') -> return Errno.INVAL
            path.startsWith('/') -> return Errno.PERM
        }

        PathWalk(base, path, maxExpansions).use { walk ->
            while (true) {

                val name = walk.next()
                val step = when {
                    name == ".." -> walk.leave()
                    !walk.finished -> walk.enter(name)
                    else -> {
                        val outcome = operation(walk.directory, name, walk.mustBeDirectory)
                        if (outcome != Errno.LOOP || !(followLast || walk.mustBeDirectory)) {
                            return outcome
                        }
                        Errno.LOOP
                    }
                }

                val errno = if (step == Errno.LOOP) walk.expand(name) else step
                if (errno != Errno.SUCCESS) {
                    return errno
                }
            }
        }
    }
}
