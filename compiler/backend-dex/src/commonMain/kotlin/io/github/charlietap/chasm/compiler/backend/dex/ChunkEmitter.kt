package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.key
import io.github.charlietap.chasm.compiler.backend.dex.analysis.FunctionAnalysis
import io.github.charlietap.chasm.compiler.backend.dex.binding.BatchConstants
import io.github.charlietap.chasm.compiler.backend.dex.lower.Chunk
import io.github.charlietap.chasm.compiler.backend.dex.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.dex.lower.LowerContext
import io.github.charlietap.chasm.compiler.backend.dex.lower.RegisterHomes
import io.github.charlietap.chasm.compiler.backend.dex.lower.Registers
import io.github.charlietap.chasm.compiler.backend.dex.lower.frameCost
import io.github.charlietap.chasm.compiler.backend.dex.lower.lowerChunkBody
import io.github.charlietap.chasm.compiler.backend.dex.lower.mixedSlots
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkFrame
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPaths
import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.PlannedChunk
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.DexterMethodTooLargeException
import io.github.charlietap.dexter.MemberAccess

internal fun interface ChunkEmitter {
    fun emit(
        analysis: FunctionAnalysis,
        homes: RegisterHomes?,
        planned: PlannedChunk,
        continuations: ContinuationIds,
    ): SplitChunk?
}

internal fun interface ChunkEmitterFactory {
    fun emitter(
        code: ClassBuilder,
        owner: String,
        constants: BatchConstants,
    ): ChunkEmitter
}

internal class DexChunkEmitters(
    private val worker: DexWorkerState,
    private val limits: MethodLimits,
) : ChunkEmitterFactory {

    override fun emitter(
        code: ClassBuilder,
        owner: String,
        constants: BatchConstants,
    ): ChunkEmitter {
        return DexChunkEmitter(worker, code, limits, owner, constants)
    }
}

internal class SplitChunk(
    val method: MethodRef,
    val cost: Int,
    val chunk: Chunk,
    val sites: MethodSites,
)

internal class DexChunkEmitter(
    private val worker: DexWorkerState,
    private val code: ClassBuilder,
    private val limits: MethodLimits,
    private val owner: String,
    private val constants: BatchConstants,
) : ChunkEmitter {
    override fun emit(
        analysis: FunctionAnalysis,
        homes: RegisterHomes?,
        planned: PlannedChunk,
        continuations: ContinuationIds,
    ): SplitChunk? {

        val registers = chunkRegisters(analysis, homes, planned.frame.held)
        if (registers.count > limits.frame) {
            return null
        }

        return planned.frame.paths.firstNotNullOfOrNull { paths -> emit(analysis, homes, planned, continuations, registers, paths) }
    }

    private fun emit(
        analysis: FunctionAnalysis,
        homes: RegisterHomes?,
        planned: PlannedChunk,
        continuations: ContinuationIds,
        registers: Registers,
        paths: ChunkPaths,
    ): SplitChunk? {

        val chunk = Chunk(
            start = planned.start,
            end = planned.end,
            entries = planned.entries,
            continuations = continuations,
            paths = paths,
            mixed = mixedSlots(analysis.facts.plan.frame.frameSlots, registers, homes),
            constants = usedConstants(analysis, planned.frame),
            usesMemory = planned.frame.usesMemory && worker.inlineMemory != null,
        )

        constants.beginMethod()
        val body = code.beginStaticMethod(worker.references.of(planned.method), registers.count, MemberAccess.Public, limits.method)
        val siteRecorder = if (worker.options.stacktraces) SiteRecorder() else null
        try {
            LowerContext(worker, analysis.facts.plan.function, analysis, registers, homes, Emitter(body, worker.references, siteRecorder), chunk, owner = owner, constants = constants).lowerChunkBody()
            body.finish()
            constants.finishMethod()

            val sites = siteRecorder?.sites() ?: MethodSites.EMPTY
            return SplitChunk(planned.method, frameCost(registers), chunk, sites)
        } catch (_: DexterMethodTooLargeException) {
            return null
        } catch (failure: Throwable) {
            body.abort()
            throw failure
        }
    }

    private fun usedConstants(
        analysis: FunctionAnalysis,
        frame: ChunkFrame,
    ): BooleanArray {

        val used = HashSet<Int>(frame.resources.size * 2)
        frame.resources.forEach { key -> used += key }

        return BooleanArray(analysis.cachedConstants.size) { index ->
            val constant = analysis.cachedConstants[index]
            constant is Resource.Memory || constant.key().bits in used
        }
    }
}

internal fun chunkRegisters(
    analysis: FunctionAnalysis,
    homes: RegisterHomes?,
    held: ByteArray?,
): Registers {

    val window = analysis.facts.window

    return Registers(
        frameSlots = analysis.facts.plan.frame.frameSlots,
        temporaries = window.temporaries,
        windowWords = window.windowWords,
        parameterWords = 3,
        cachedConstants = analysis.cachedConstants.size,
        unsafeMemory = analysis.unsafeMemory,
        inlineMemory = analysis.usesInlineMemory,
        callBuffer = analysis.facts.lanes.valueWords > 0,
        homes = homes,
        held = held,
        chunk = true,
    )
}
