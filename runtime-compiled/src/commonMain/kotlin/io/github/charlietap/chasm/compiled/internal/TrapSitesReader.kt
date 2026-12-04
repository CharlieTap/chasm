package io.github.charlietap.chasm.compiled.internal

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.compiled.format.TrapSites
import io.github.charlietap.chasm.compiled.format.readTrapSites
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import java.io.IOException

internal class TrapSitesReader {

    fun read(
        resources: ModuleResources,
        root: String,
        stacktraces: Boolean,
    ): Result<TrapSites?, String> {

        if (!stacktraces) {
            return Ok(null)
        }

        val path = trapSitesResource(root)

        return try {
            val stream = resources.open(path) ?: return Err("resource $path is missing")
            Ok(stream.use(::readTrapSites))
        } catch (_: IOException) {
            Err("resource $path cannot be read")
        }
    }
}
