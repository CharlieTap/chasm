package io.github.charlietap.dexter

import io.github.charlietap.dexter.FragmentSamples.DEFINITIONS
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals

class FragmentThreadTest {

    private val executor = Executors.newFixedThreadPool(4)

    @AfterTest
    fun shutDown() {
        executor.shutdownNow()
        executor.awaitTermination(10, TimeUnit.SECONDS)
    }

    @Test
    fun `fragments built on several threads write the bytes of one thread`() {
        val expected = FragmentSamples.direct()

        repeat(20) {
            val fragments = DEFINITIONS.map { define -> executor.submit(Callable { Dexter().detach(define) }) }
            val bytes = Dexter().assemble { for (fragment in fragments) add(fragment.get()) }
            assertContentEquals(expected, bytes)
        }
    }

    @Test
    fun `one fragment can be added on several threads at once`() {
        val fragment = Dexter().detach { for (define in DEFINITIONS) define() }
        val expected = FragmentSamples.direct()

        val files = List(16) { executor.submit(Callable { Dexter().assemble { add(fragment) } }) }

        for (file in files) assertContentEquals(expected, file.get())
    }
}
