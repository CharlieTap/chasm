@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.chasm.decoder.parallel

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.decoder.context.CodeBodyDecoderContext
import io.github.charlietap.chasm.decoder.decoder.instruction.ExpressionDecoder
import io.github.charlietap.chasm.decoder.decoder.instruction.InstructionDecoder
import io.github.charlietap.chasm.decoder.decoder.section.code.CodeEntry
import io.github.charlietap.chasm.decoder.decoder.section.code.CodeEntryDecoder
import io.github.charlietap.chasm.decoder.decoder.section.code.FunctionBody
import io.github.charlietap.chasm.decoder.decoder.section.code.LocalEntryDecoder
import io.github.charlietap.chasm.decoder.decoder.vector.CodeBodyVectorDecoder
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.reader.BufferedWasmBinaryReader
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class BodyWorker(
    private val context: ParallelDecoderContext,
    private val scope: ParallelTaskScope,
) {
    private val reader = BufferedWasmBinaryReader(context.bytes, 0, 0)
    private val bodyContext = CodeBodyDecoderContext(context.config, reader, types = context.sectionContext.types)
    private val offsets = if (context.locatesInstructions) InstructionOffsetBuffer() else null
    private var bodyObserver: DecodedBodyObserver? = null

    // batches decoded while the observer was still pending
    private val unobserved = ArrayList<Int>()

    val requiresDataCount: Boolean
        get() = bodyContext.requiresDataCount

    fun decode(batch: Int) {
        val state = context.observerState.load()
        val observer = if (state == ObserverState.FOLLOWING) bodyObserver() else null

        if (observer != null) replayUnobserved(observer)
        decodeBatch(batch, observer)
        if (state == ObserverState.PENDING) unobserved += batch
    }

    /** Returns the batches still to be shown to the observer. */
    fun finish(): List<Int> {
        val state = context.observerState.load()

        if (state == ObserverState.FOLLOWING && unobserved.isNotEmpty()) replayUnobserved(bodyObserver())
        if (state != ObserverState.PENDING) unobserved.clear()
        return unobserved
    }

    private fun bodyObserver(): DecodedBodyObserver =
        bodyObserver ?: decodedBodyObserver(checkNotNull(context.observer)).also { bodyObserver = it }

    private fun replayUnobserved(observer: DecodedBodyObserver) {
        for (index in unobserved.indices) {
            scope.ensureActive()
            replayBatch(context, unobserved[index], observer)
        }
        unobserved.clear()
    }

    private fun decodeBatch(batch: Int, observer: DecodedBodyObserver?) {
        for (bodyIndex in context.batches.start(batch) until context.batches.end(batch)) {
            if (context.failures.isBeyond(bodyOrder(bodyIndex))) continue

            reader.reset(context.bodies.starts[bodyIndex], context.bodies.ends[bodyIndex])
            val failure = decodeCodeBody(bodyContext, context, bodyIndex, offsets)
            if (failure != null) {
                context.failures.report(bodyOrder(bodyIndex), failure)
                continue
            }
            observer?.observe(context, bodyIndex)
        }
    }
}

private fun decodeCodeBody(
    context: CodeBodyDecoderContext,
    decoding: ParallelDecoderContext,
    bodyIndex: Int,
    offsets: InstructionOffsetBuffer?,
): WasmDecodeError? = failureOf {
    val entry = if (offsets == null) CodeEntryDecoder(context) else LocatedCodeEntryDecoder(context, offsets)
    entry.fold(
        success = { codeEntry ->
            if (offsets != null) {
                decoding.instructionOffsets[bodyIndex] = offsets.toIntArray()
            }
            decoding.decodedBodies[bodyIndex] = FunctionBody(Index.FunctionIndex(bodyIndex.toUInt()), codeEntry.locals, codeEntry.body)
            Ok(Unit)
        },
        failure = ::Err,
    )
}

private fun LocatedCodeEntryDecoder(
    context: CodeBodyDecoderContext,
    offsets: InstructionOffsetBuffer,
): Result<CodeEntry, WasmDecodeError> = CodeEntryDecoder(
    context = context,
    localEntryDecoder = ::LocalEntryDecoder,
    expressionDecoder = { scopedContext ->
        offsets.clear()
        ExpressionDecoder(
            context = scopedContext,
            instructionDecoder = ::InstructionDecoder,
            onInstruction = { offsets.add(scopedContext.reader.position().toInt()) },
        )
    },
    vectorDecoder = ::CodeBodyVectorDecoder,
)
