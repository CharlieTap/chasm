package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.MemoryInstruction
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.target.TrapSiteResolver
import io.github.charlietap.chasm.compiler.frontend.diagnostic.NO_SOURCE_INDEX
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.compiler.frontend.diagnostic.trapSiteMemories
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites

@InternalChasmApi
class TrapSiteSource(
    private val module: Module,
    private val code: CirModule,
    private val locations: SourceLocations,
    private val sourceLocator: TrapSourceLocator,
) : TrapSiteResolver {

    override fun resolve(
        definedFunction: Int,
        isSplit: Boolean,
        methods: List<MethodSites>,
    ): FunctionTrapSites {

        val recorded = locations as? SourceLocations.Recorded ?: return FunctionTrapSites.EMPTY
        val body = module.functions[definedFunction].body.instructions
        val provenance = checkNotNull(code.functions[definedFunction].provenance) {
            "function $definedFunction was compiled without provenance"
        }
        val instructionOffsets = recorded.instructionOffsets[definedFunction]

        val siteCount = methods.sumOf { method -> method.size }
        val chunkStarts = if (isSplit) IntArray(methods.size) else IntArray(0)
        val offsets = IntArray(siteCount)
        val memories = IntArray(siteCount)
        val accessCount = methods.sumOf { method -> method.accessSites.size }
        val accessSites = IntArray(accessCount)
        val accesses = LongArray(accessCount)
        var functionSite = 0
        var functionAccess = 0
        methods.forEachIndexed { chunk, method ->

            if (isSplit) {
                chunkStarts[chunk] = functionSite
            }

            for (methodAccess in method.accessSites.indices) {
                accessSites[functionAccess] = functionSite + method.accessSites[methodAccess]
                accesses[functionAccess] = method.accesses[methodAccess]
                functionAccess++
            }

            for (methodSite in 0 until method.size) {

                val position = method.positions[methodSite]
                val source = if (position == SiteRecorder.NO_POSITION) {
                    NO_SOURCE_INDEX
                } else {
                    sourceLocator.sourceIndex(
                        body = body,
                        start = provenance.sourceStart[position],
                        end = provenance.sourceEnd[position],
                        fusedPart = method.fusedParts[methodSite],
                    )
                }

                offsets[functionSite] = if (source == NO_SOURCE_INDEX) -1 else instructionOffsets[source]
                val instruction = body.getOrNull(source)
                memories[functionSite] = if (instruction is MemoryInstruction) trapSiteMemories(instruction) else 0
                functionSite++
            }
        }

        return FunctionTrapSites(chunkStarts, offsets, memories, accessSites, accesses)
    }
}
