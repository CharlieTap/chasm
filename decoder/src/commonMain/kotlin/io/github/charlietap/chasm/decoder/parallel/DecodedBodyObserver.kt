package io.github.charlietap.chasm.decoder.parallel

import io.github.charlietap.chasm.decoder.FunctionBodyObserver
import io.github.charlietap.chasm.decoder.LocatedFunctionBodyObserver
import io.github.charlietap.chasm.decoder.ModuleDecodeObserver

internal sealed interface DecodedBodyObserver {

    fun observe(
        context: ParallelDecoderContext,
        bodyIndex: Int,
    )
}

internal class PlainBodyObserver(
    private val observer: FunctionBodyObserver,
) : DecodedBodyObserver {

    override fun observe(
        context: ParallelDecoderContext,
        bodyIndex: Int,
    ) {
        val body = context.decodedBodies[bodyIndex] ?: return
        observer.body(bodyIndex, body.locals, body.body)
    }
}

internal class LocatedBodyObserver(
    private val observer: LocatedFunctionBodyObserver,
) : DecodedBodyObserver {

    override fun observe(
        context: ParallelDecoderContext,
        bodyIndex: Int,
    ) {
        val body = context.decodedBodies[bodyIndex] ?: return
        val offsets = checkNotNull(context.instructionOffsets[bodyIndex]) { "body $bodyIndex decoded without its instruction offsets" }
        context.instructionOffsets[bodyIndex] = null
        observer.body(bodyIndex, body.locals, body.body, offsets)
    }
}

internal fun decodedBodyObserver(observer: ModuleDecodeObserver): DecodedBodyObserver {
    return when (observer) {
        is ModuleDecodeObserver.Bodies -> PlainBodyObserver(observer.bodyObserver())
        is ModuleDecodeObserver.LocatedBodies -> LocatedBodyObserver(observer.bodyObserver())
    }
}
