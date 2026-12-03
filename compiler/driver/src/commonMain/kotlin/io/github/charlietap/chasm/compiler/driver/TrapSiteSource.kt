package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Function
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.frontend.diagnostic.FunctionTrapSiteTable
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites

@InternalChasmApi
class TrapSiteSource(
    private val trapSiteTable: FunctionTrapSiteTable,
) {

    fun sites(
        function: Function,
        compiled: CirFunction,
        instructionOffsets: IntArray,
    ): FunctionTrapSites? {

        val table = trapSiteTable(function, compiled, instructionOffsets) ?: return null

        return FunctionTrapSites(chunkStarts = IntArray(0), offsets = table.offsets, memories = table.memories)
    }
}
