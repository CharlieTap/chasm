package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.format.TrapSites
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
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
    ): ChasmResult<TrapSites?, CompiledModuleError> {

        if (!stacktraces) {
            return ChasmResult.Success(null)
        }

        val path = trapSitesResource(root)

        return try {

            val stream = resources.open(path) ?: return malformed("resource $path is missing")
            val bytes = stream.use { input -> input.readBytes() }

            if (stamper.stamp(bytes) != compiledModule.trapSitesStamp()) {
                return malformed("resource $path is not this module's trap site table")
            }

            val sites = opener.open(bytes) ?: return malformed("resource $path is not a trap site table")
            ChasmResult.Success(sites)
        } catch (_: IOException) {
            unreadable("resource $path cannot be read")
        }
    }
}
