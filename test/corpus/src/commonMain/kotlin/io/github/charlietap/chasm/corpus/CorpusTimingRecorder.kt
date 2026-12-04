package io.github.charlietap.chasm.corpus

import io.github.charlietap.chasm.corpus.engine.EngineStages
import io.github.charlietap.corpus.lib.measurement.Timings
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class CorpusTimingRecorder : EngineStages {
    var moduleBuildCount: Int = 0

    private var decodeNanos: Long = 0
    private var validateNanos: Long = 0
    private var moduleNanos: Long = 0
    private var compileNanos: Long = 0
    private var inputNanos: Long = 0
    private var loadNanos: Long = 0
    private var instantiateNanos: Long = 0
    private var firstInstantiateNanos: Long = 0
    private var instantiationCount: Int = 0
    private var firstCallNanos: Long = 0
    private var firstResultNanos: Long = 0
    private var invocationCount: Int = 0
    private var inputOrigin: TimeMark? = null

    @PublishedApi
    internal var executeNanos: Long = 0

    @PublishedApi
    internal var harnessNanos: Long = 0
        private set

    @PublishedApi
    internal var executeDepth: Int = 0
        private set

    fun <T> decode(block: () -> T): T {
        return measure(block) { elapsed -> decodeNanos += elapsed }
    }

    fun <T> validate(block: () -> T): T {
        return measure(block) { elapsed -> validateNanos += elapsed }
    }

    fun <T> module(block: () -> T): T {
        return measure(block) { elapsed -> moduleNanos += elapsed }
    }

    override suspend fun <T> compile(block: suspend () -> T): T {

        val start = TimeSource.Monotonic.markNow()

        return try {
            block()
        } finally {
            compileNanos += start.elapsedNow().inWholeNanoseconds
        }
    }

    override fun <T> input(block: () -> T): T {

        if (inputOrigin == null) {
            inputOrigin = TimeSource.Monotonic.markNow()
        }

        return measure(block) { elapsed -> inputNanos += elapsed }
    }

    override fun <T> load(block: () -> T): T {
        return measure(block) { elapsed -> loadNanos += elapsed }
    }

    fun <T> instantiate(block: () -> T): T {
        return measure(block) { elapsed ->
            instantiateNanos += elapsed
            if (instantiationCount == 0) {
                firstInstantiateNanos = elapsed
            }
            instantiationCount++
        }
    }

    inline fun <T> execute(block: () -> T): T {
        return outermostExecution(block) { elapsed -> executeNanos += elapsed }
    }

    inline fun <T> invocation(block: () -> T): T {

        val harnessBefore = harnessNanos

        return outermostExecution(block) { elapsed ->
            executeNanos += elapsed
            invoked(elapsed - (harnessNanos - harnessBefore))
        }
    }

    @PublishedApi
    internal inline fun <T> outermostExecution(
        block: () -> T,
        record: (Long) -> Unit,
    ): T {

        if (executeDepth > 0) {
            return block()
        }

        executeDepth++
        return try {
            measure(block, record)
        } finally {
            executeDepth--
        }
    }

    @PublishedApi
    internal fun invoked(callNanos: Long) {

        if (invocationCount == 0) {
            firstCallNanos = callNanos
            firstResultNanos = inputOrigin?.elapsedNow()?.inWholeNanoseconds ?: 0
        }

        invocationCount++
    }

    inline fun <T> harness(block: () -> T): T {

        if (executeDepth == 0) {
            return block()
        }

        return measure(block) { elapsed -> harnessNanos += elapsed }
    }

    fun timings(totalNanos: Long): Timings {
        return Timings(
            totalNanos = totalNanos,
            decodeNanos = decodeNanos,
            validateNanos = validateNanos,
            moduleNanos = moduleNanos,
            instantiateNanos = instantiateNanos,
            executeNanos = executeNanos - harnessNanos,
            compileNanos = compileNanos,
            inputNanos = inputNanos,
            loadNanos = loadNanos,
            firstInstantiateNanos = firstInstantiateNanos,
            firstCallNanos = firstCallNanos,
            firstResultNanos = firstResultNanos,
        )
    }

    inline fun <T> measure(
        block: () -> T,
        record: (Long) -> Unit,
    ): T {

        val start = TimeSource.Monotonic.markNow()

        return try {
            block()
        } finally {
            record(start.elapsedNow().inWholeNanoseconds)
        }
    }
}
