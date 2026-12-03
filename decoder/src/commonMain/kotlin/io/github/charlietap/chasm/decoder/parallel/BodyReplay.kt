package io.github.charlietap.chasm.decoder.parallel

/** Shows [observer] the bodies of a batch that was decoded before it could follow them. */
internal fun replayBatch(
    context: ParallelDecoderContext,
    batch: Int,
    observer: DecodedBodyObserver,
) {
    for (bodyIndex in context.batches.start(batch) until context.batches.end(batch)) {
        observer.observe(context, bodyIndex)
    }
}
