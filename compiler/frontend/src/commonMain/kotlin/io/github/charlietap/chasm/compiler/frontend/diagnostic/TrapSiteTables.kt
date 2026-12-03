package io.github.charlietap.chasm.compiler.frontend.diagnostic

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.Instruction
import io.github.charlietap.chasm.ast.module.Function
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.Provenance

@InternalChasmApi
class TrapSiteTable(
    val offsets: IntArray,
    val memories: IntArray,
)

@InternalChasmApi
typealias TrapSiteTables = (Module, CirModule, List<IntArray?>) -> Map<Int, TrapSiteTable>

@InternalChasmApi
fun TrapSiteTables(
    module: Module,
    code: CirModule,
    bodyOffsets: List<IntArray?>,
): Map<Int, TrapSiteTable> {
    val tables = HashMap<Int, TrapSiteTable>()
    code.functions.forEachIndexed { defined, function ->
        val provenance = function.provenance ?: return@forEachIndexed
        val body = module.functions.getOrNull(defined)?.body?.instructions ?: return@forEachIndexed
        val offsets = bodyOffsets.getOrNull(defined) ?: return@forEachIndexed
        tables[function.index.index] = trapSiteTable(body, provenance, offsets) ?: return@forEachIndexed
    }
    return tables
}

@InternalChasmApi
typealias FunctionTrapSiteTable = (Function, CirFunction, IntArray) -> TrapSiteTable?

@InternalChasmApi
fun FunctionTrapSiteTable(
    function: Function,
    compiled: CirFunction,
    instructionOffsets: IntArray,
): TrapSiteTable? {

    val provenance = compiled.provenance ?: return null

    return trapSiteTable(function.body.instructions, provenance, instructionOffsets)
}

internal fun trapSiteTable(
    body: List<Instruction>,
    provenance: Provenance,
    offsets: IntArray,
): TrapSiteTable? {
    if (offsets.size != body.size) return null
    val count = provenance.sourceStart.size
    val siteOffsets = IntArray(count)
    val memories = IntArray(count)
    for (position in 0 until count) {
        val source = trapSourceIndex(body, provenance.sourceStart[position], provenance.sourceEnd[position])
        siteOffsets[position] = offsets.getOrElse(source) { NO_SOURCE_INDEX }
        memories[position] = trapSiteMemories(body.getOrNull(source))
    }
    return TrapSiteTable(siteOffsets, memories)
}
