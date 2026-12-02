package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.analysis.gc.UnsupportedShape
import io.github.charlietap.chasm.compiler.backend.dex.lower.LoweringRejection
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroup
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ChunkPlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkResult
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.UnitOutcomes
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexFragment
import io.github.charlietap.dexter.DexterException
import io.github.charlietap.dexter.DexterFileFullException

internal class DexUnitWriters(
    private val context: DexModuleContext,
    private val helpers: ChunkHelpers<DexFragment>,
    private val ledger: ShapeLedger,
) : UnitWriters<DexFragment> {

    override fun create(): UnitWriter<DexFragment> {
        return DexUnitWriter(context, ShapingFunctionLowerer(helpers, ledger))
    }
}

internal class DexUnitWriter(
    private val context: DexModuleContext,
    private val functionLowerer: FunctionLowerer,
) : UnitWriter<DexFragment> {

    private val worker = DexWorkerState(context)

    override val chunkGroups: ChunkGroupBuilder<DexFragment> = DexHelperGroups(
        worker = worker,
        groups = DexGroupEmitter(worker, context.profile.limits, RegisterHomesAssigner(), DexChunkEmitters(worker, context.profile.limits)),
    )

    private val dexter = context.dexters.create()

    override fun write(unit: CodeUnit): UnitResult<DexFragment> {

        val files = context.plan.classes.files
        val wholeFile = unit.batches == files[unit.file]

        return try {
            UnitResult.Written(attempt(unit, listOf(unit.batches), finishes = wholeFile && files.size > 1, signaturesWithCode = true))
        } catch (_: DexterFileFullException) {
            perBatch(unit)
        } catch (tooLarge: DexterException) {
            UnitResult.TooLarge(unit, tooLarge.message ?: tooLarge.toString())
        } catch (unsupported: LoweringRejection) {
            UnitResult.Unsupported(unit, unsupported.message.orEmpty())
        } catch (unsupported: UnsupportedShape) {
            UnitResult.Unsupported(unit, unsupported.message.orEmpty())
        }
    }

    private fun perBatch(unit: CodeUnit): UnitResult<DexFragment> {
        return try {
            UnitResult.Written(attempt(unit, unit.batches.map { batch -> batch..batch }, finishes = false, signaturesWithCode = false))
        } catch (tooLarge: DexterException) {
            UnitResult.TooLarge(unit, tooLarge.message ?: tooLarge.toString())
        } catch (unsupported: LoweringRejection) {
            UnitResult.Unsupported(unit, unsupported.message.orEmpty())
        } catch (unsupported: UnsupportedShape) {
            UnitResult.Unsupported(unit, unsupported.message.orEmpty())
        }
    }

    private fun attempt(
        unit: CodeUnit,
        files: List<IntRange>,
        finishes: Boolean,
        signaturesWithCode: Boolean,
    ): UnitOutcomes<DexFragment> {

        val facts = worker.newEmissionFacts()
        val outcomes = ArrayList<FunctionOutcome>()
        val generated = ArrayList<String>()
        val fragments = ArrayList<DexFragment>()
        val dexFiles = ArrayList<ByteArray>()

        if (!signaturesWithCode && unit.batches.first == 0 && context.plan.signatures.count > 0) {
            fragments += signatureFragments()
        }
        for (batches in files) {
            val file = dexter.beginFile()
            try {
                worker.recordingFacts(facts) {
                    for (batch in batches) {
                        lowerBatch(batch, file, outcomes, generated, signaturesWithCode)
                    }
                }
                if (finishes) {
                    dexFiles += file.finish()
                } else {
                    fragments += file.detach()
                }
            } catch (failure: Throwable) {
                file.abort()
                throw failure
            }
        }

        return UnitOutcomes(unit, outcomes, facts, StagedCode(generated = generated, fragments = fragments, dexFiles = dexFiles))
    }

    private fun signatureFragments(): List<DexFragment> {

        val signatures = context.plan.signatures
        val ids = List(signatures.count) { index -> SignatureId(index) }

        return ClassBoundaryFragments(dexter) { file, id: SignatureId -> writeSignature(file, id) }.write(ids).fragments
    }

    private fun writeSignatures(file: DexFile) {
        for (index in 0 until context.plan.signatures.count) {
            writeSignature(file, SignatureId(index))
        }
    }

    private fun writeSignature(
        file: DexFile,
        id: SignatureId,
    ) {
        val signatures = context.plan.signatures
        file.addInterface(ClassType(signatures.signatureClass(id))).addAbstractMethod(worker.references.of(signatures.typedCall(id)))
    }

    private fun lowerBatch(
        batch: Int,
        file: DexFile,
        outcomes: MutableList<FunctionOutcome>,
        generated: MutableList<String>,
        signaturesWithCode: Boolean,
    ) {

        if (batch == 0 && signaturesWithCode) {
            writeSignatures(file)
        }
        val owner = context.names.code(batch)
        val classBuilder = worker.codeClassBuilder(file, owner)
        worker.constants.begin(owner)
        generated += owner

        for (function in context.batches[batch]) {
            val outcome = functionLowerer.lower(worker, function, file, classBuilder)
            outcomes += outcome
            if (outcome is FunctionOutcome.Emitted) {
                generated += outcome.classes
                outcome.groupFacts.forEach(worker.emissionFacts::merge)
            }
        }

        worker.constants.declare(classBuilder)
    }
}

internal class DexHelperGroups(
    private val worker: DexWorkerState,
    private val groups: DexGroupEmitter,
) : ChunkGroupBuilder<DexFragment> {

    override fun build(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<DexFragment> {

        try {
            return groups.detached(plan, chunks, group)
        } finally {
            worker.forgetAnalysis()
        }
    }
}
