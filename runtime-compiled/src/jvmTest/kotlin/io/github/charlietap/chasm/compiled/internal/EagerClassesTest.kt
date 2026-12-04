package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EagerClassesTest {

    private val loader = EagerClassesTest::class.java.classLoader

    @Test
    fun `classes are initialised once across instances`() = runTest {

        val initializer = CountingInitializer()
        val eager = EagerClasses(loader, CLASSES, LoaderClassResolver(), initializer)

        eager.initialize()
        eager.initialize()

        assertEquals(1, initializer.calls)
        assertEquals(CLASSES, initializer.classes)
    }

    @Test
    fun `concurrent first instances wait for one initialisation`() = runTest {

        val release = CompletableDeferred<Unit>()
        val initializer = CountingInitializer { release.await() }
        val eager = EagerClasses(loader, CLASSES, LoaderClassResolver(), initializer)

        val first = async { eager.initialize() }
        val second = async { eager.initialize() }
        runCurrent()

        assertFalse(first.isCompleted)
        assertFalse(second.isCompleted)
        release.complete(Unit)
        first.await()
        second.await()
        assertEquals(1, initializer.calls)
    }

    @Test
    fun `a cancelled initialisation runs again`() = runTest {

        var cancelling = true
        val initializer = CountingInitializer {
            if (cancelling) {
                awaitCancellation()
            }
        }
        val eager = EagerClasses(loader, CLASSES, LoaderClassResolver(), initializer)

        val first = launch { eager.initialize() }
        runCurrent()
        first.cancelAndJoin()
        cancelling = false
        eager.initialize()

        assertTrue(first.isCancelled)
        assertEquals(2, initializer.calls)
    }

    @Test
    fun `an initialiser that throws is reported again by the next instance`() = runTest {

        val initializer = CountingInitializer { throw NoClassDefFoundError("chasm.compiled.eager.Broken") }
        val eager = EagerClasses(loader, CLASSES, LoaderClassResolver(), initializer)

        assertFailsWith<NoClassDefFoundError> { eager.initialize() }
        assertFailsWith<NoClassDefFoundError> { eager.initialize() }
        assertEquals(2, initializer.calls)
    }

    @Test
    fun `a module without eager classes initialises nothing`() = runTest {

        val initializer = CountingInitializer()
        val eager = EagerClasses(loader, emptyList(), LoaderClassResolver(), initializer)

        eager.initialize()

        assertEquals(0, initializer.calls)
    }

    @Test
    fun `a class another loader defines fails before any class of the list is initialised`() = runTest {

        val first = "chasm.compiled.eager.foreign.First"
        val last = "chasm.compiled.eager.foreign.Last"
        val foreign = EagerClassesTest::class.java.name
        val initializer = ParallelCodeClassInitializer(CallerParticipatingParallelTaskExecutor(Dispatchers.Default, 4))
        val eager = EagerClasses(InitialisingClasses(listOf(first, last)), listOf(first, foreign, last), OwnedClassResolver(), initializer)

        val failure = assertFailsWith<ForeignClassException> { eager.initialize() }

        assertEquals(foreign, failure.className)
        assertNull(System.getProperty("$first.initialised"))
        assertNull(System.getProperty("$last.initialised"))
    }

    @Test
    fun `a class missing from the loader fails before any class of the list is initialised`() = runTest {

        val first = "chasm.compiled.eager.missing.First"
        val missing = "chasm.compiled.eager.missing.Absent"
        val initializer = ParallelCodeClassInitializer(CallerParticipatingParallelTaskExecutor(Dispatchers.Default, 4))
        val eager = EagerClasses(InitialisingClasses(listOf(first)), listOf(first, missing), OwnedClassResolver(), initializer)

        val failure = assertFailsWith<ForeignClassException> { eager.initialize() }

        assertEquals(missing, failure.className)
        assertNull(System.getProperty("$first.initialised"))
    }

    @Test
    fun `a class from the loader's parent initialises with the loader resolver`() = runTest {

        val name = "chasm.compiled.eager.parent.Defined"
        val initializer = ParallelCodeClassInitializer(CallerParticipatingParallelTaskExecutor(Dispatchers.Default, 4))
        val eager = EagerClasses(ChildLoader(InitialisingClasses(listOf(name))), listOf(name), LoaderClassResolver(), initializer)

        eager.initialize()

        assertEquals("true", System.getProperty("$name.initialised"))
    }

    @Test
    fun `a foreign class leaves the executor ready for the next initialisation`() = runTest {

        val names = List(16) { index -> "chasm.compiled.eager.next.Class$index" }
        val loader = InitialisingClasses(names)
        val initializer = ParallelCodeClassInitializer(CallerParticipatingParallelTaskExecutor(Dispatchers.Default, 4))

        assertFailsWith<ForeignClassException> { initializer.initialize(loader, names + "chasm.compiled.eager.next.Absent", OwnedClassResolver()) }
        initializer.initialize(loader, names, OwnedClassResolver())

        assertTrue(names.all { name -> System.getProperty("$name.initialised") == "true" })
    }

    private class CountingInitializer(
        private val work: suspend () -> Unit = {},
    ) : CodeClassInitializer {

        var calls = 0

        var classes: List<String> = emptyList()

        override suspend fun initialize(
            loader: ClassLoader,
            classes: List<String>,
            resolver: ClassResolver,
        ) {

            calls++
            this.classes = classes

            work()
        }
    }

    private companion object {
        val CLASSES = listOf("chasm.compiled.eager.Module\$Code0", "chasm.compiled.eager.Module\$Sig0")
    }
}
