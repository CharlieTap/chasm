package io.github.charlietap.chasm.compiled.internal

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.format.TrapSites
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import java.io.IOException

internal class TrapSitesReader(
    private val stamper: TrapSitesStamper,
    private val opener: TrapSitesOpener,
) {

    fun read(
        resources: ModuleResources,
        root: String,
        compiledModule: CompiledModule,
        stacktraces: Boolean,
    ): Result<TrapSites?, String> {

        if (!stacktraces) {
            return Ok(null)
        }

        val path = trapSitesResource(root)

        return try {

            val stream = resources.open(path) ?: return Err("resource $path is missing")
            val bytes = stream.use { input -> input.readBytes() }

            if (stamper.stamp(bytes) != compiledModule.trapSitesStamp()) {
                return Err("resource $path is not this module's trap site table")
            }

            val sites = opener.open(bytes) ?: return Err("resource $path is not a trap site table")
            Ok(sites)
        } catch (_: IOException) {
            Err("resource $path cannot be read")
        }
    }
}
