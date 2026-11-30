package io.github.charlietap.chasm.corpus

import java.lang.management.ManagementFactory
import javax.management.ObjectName
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class HotSpotSettling : RuntimeSettling {

    private val server = ManagementFactory.getPlatformMBeanServer()

    override fun settle() {

        System.gc()

        val deadline = TimeSource.Monotonic.markNow() + IDLE_TIMEOUT
        while (!compilersIdle() && deadline.hasNotPassedNow()) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun compilersIdle(): Boolean {

        val queue = server.invoke(DIAGNOSTIC_COMMAND, COMPILER_QUEUE, arrayOf<Any?>(null), arrayOf(Array<String>::class.java.name)) as String

        return queue.lines()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .all { line -> line.endsWith(':') || line == EMPTY_QUEUE }
    }

    private companion object {
        val DIAGNOSTIC_COMMAND = ObjectName("com.sun.management:type=DiagnosticCommand")
        const val COMPILER_QUEUE = "compilerQueue"
        const val EMPTY_QUEUE = "Empty"
        const val POLL_MILLIS = 10L
        val IDLE_TIMEOUT = 5.seconds
    }
}
