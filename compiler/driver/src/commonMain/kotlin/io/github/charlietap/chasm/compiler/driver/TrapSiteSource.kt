package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSiteTables
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites

@InternalChasmApi
typealias FunctionBodyOffsets = (ModuleConfig, ByteArray) -> List<IntArray?>

@InternalChasmApi
class TrapSiteSource(
    private val bodyOffsets: FunctionBodyOffsets,
    private val trapSiteTables: TrapSiteTables,
) {

    fun bodyOffsets(source: SourceModule): List<IntArray?>? {
        val binary = source.binary ?: return null
        return bodyOffsets(ModuleConfig(), binary)
    }

    fun sites(
        module: Module,
        code: CirModule,
        offsets: List<IntArray?>,
    ): Map<Int, FunctionTrapSites> {
        return trapSiteTables(module, code, offsets)
            .mapValues { (_, table) -> FunctionTrapSites(chunkStarts = IntArray(0), offsets = table.offsets, memories = table.memories) }
    }
}
