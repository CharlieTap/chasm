package io.github.charlietap.chasm.corpus

import kotlin.test.Test
import kotlin.test.assertEquals

class MeasurementThreadTest {

    @Test
    fun `raises the priority on the fixture thread and records what it reads back before the body runs`() {

        val events = mutableListOf<String>()
        val thread = MeasurementThread(
            thread = RecordingFixtureThread(events),
            scheduling = FakeThreadScheduling(events),
            conditions = RecordingThreadConditions(events),
        )

        val result = thread.run {
            events += "body"
            42
        }

        assertEquals(42, result)
        assertEquals(
            listOf(
                "thread started",
                "priority raised",
                "priority read",
                "recorded priority=-4",
                "body",
                "thread finished",
            ),
            events,
        )
    }

    private class RecordingFixtureThread(
        private val events: MutableList<String>,
    ) : FixtureThread {

        override fun <T> run(body: () -> T): T {

            events += "thread started"
            val result = body()
            events += "thread finished"

            return result
        }
    }

    private class FakeThreadScheduling(
        private val events: MutableList<String>,
    ) : CurrentThreadScheduling {

        override fun raisePriority() {
            events += "priority raised"
        }

        override fun priority(): Int {

            events += "priority read"

            return -4
        }
    }

    private class RecordingThreadConditions(
        private val events: MutableList<String>,
    ) : ThreadConditions {

        override fun record(priority: Int) {
            events += "recorded priority=$priority"
        }
    }
}
