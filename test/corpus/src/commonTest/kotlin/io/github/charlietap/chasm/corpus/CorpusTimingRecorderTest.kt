package io.github.charlietap.chasm.corpus

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class CorpusTimingRecorderTest {

    @Test
    fun `the first instantiation is recorded and later ones only add to the sum`() {

        val recorder = CorpusTimingRecorder()

        recorder.instantiate {
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
            }
        }
        val first = recorder.timings(0).firstInstantiateNanos
        recorder.instantiate {
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
            }
        }
        val timings = recorder.timings(0)

        assertEquals(first, timings.firstInstantiateNanos)
        assertTrue(timings.instantiateNanos >= first + 1_000_000, timings.toString())
    }

    @Test
    fun `the first invocation is recorded less the harness time inside it`() {

        val recorder = CorpusTimingRecorder()
        val wall = TimeSource.Monotonic.markNow()

        recorder.invocation {
            recorder.harness {
                val start = TimeSource.Monotonic.markNow()
                while (start.elapsedNow().inWholeNanoseconds < 5_000_000) {
                }
            }
        }
        val wallNanos = wall.elapsedNow().inWholeNanoseconds
        val timings = recorder.timings(0)

        assertTrue(timings.firstCallNanos <= wallNanos - 5_000_000, "$timings of $wallNanos")
        assertTrue(timings.executeNanos <= wallNanos - 5_000_000, "$timings of $wallNanos")
    }

    @Test
    fun `a nested invocation is not a first call`() {

        val recorder = CorpusTimingRecorder()

        recorder.invocation {
            recorder.invocation {
                val start = TimeSource.Monotonic.markNow()
                while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
                }
            }
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
            }
        }
        val timings = recorder.timings(0)

        assertTrue(timings.firstCallNanos >= 2_000_000, timings.toString())
        assertEquals(timings.executeNanos, timings.firstCallNanos)
    }

    @Test
    fun `a suspending compile block is timed across its suspension`() {

        val recorder = CorpusTimingRecorder()

        runBlocking {
            recorder.compile {
                yield()
                val start = TimeSource.Monotonic.markNow()
                while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
                }
            }
        }

        assertTrue(recorder.timings(0).compileNanos >= 1_000_000)
    }

    @Test
    fun `time to first result runs from the input open to the end of the first invocation`() {

        val recorder = CorpusTimingRecorder()
        val wall = TimeSource.Monotonic.markNow()

        recorder.input {
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
            }
        }
        val between = TimeSource.Monotonic.markNow()
        while (between.elapsedNow().inWholeNanoseconds < 20_000_000) {
        }
        recorder.invocation {
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 1_000_000) {
            }
        }
        val wallToFirstResult = wall.elapsedNow().inWholeNanoseconds
        recorder.invocation {
            val start = TimeSource.Monotonic.markNow()
            while (start.elapsedNow().inWholeNanoseconds < 30_000_000) {
            }
        }
        val firstResult = recorder.timings(0).firstResultNanos

        assertTrue(firstResult >= 22_000_000, firstResult.toString())
        assertTrue(firstResult <= wallToFirstResult, "$firstResult of $wallToFirstResult")
    }

    @Test
    fun `time to first result is zero without an invocation or without an input`() {

        val withoutInvocation = CorpusTimingRecorder()
        withoutInvocation.input {}
        val withoutInput = CorpusTimingRecorder()
        withoutInput.invocation {}

        assertEquals(0, withoutInvocation.timings(0).firstResultNanos)
        assertEquals(0, withoutInput.timings(0).firstResultNanos)
    }
}
