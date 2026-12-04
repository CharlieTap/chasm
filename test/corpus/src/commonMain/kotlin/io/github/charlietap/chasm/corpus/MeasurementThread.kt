package io.github.charlietap.chasm.corpus

class MeasurementThread(
    private val thread: FixtureThread,
    private val scheduling: CurrentThreadScheduling,
    private val conditions: ThreadConditions,
) : FixtureThread {

    override fun <T> run(body: () -> T): T {
        return thread.run {

            scheduling.raisePriority()
            conditions.record(scheduling.priority())

            body()
        }
    }
}
